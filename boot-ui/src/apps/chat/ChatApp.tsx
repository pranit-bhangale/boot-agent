import { useEffect, useRef, useState } from "react";
import { AlertTriangle, Bot, Moon, RefreshCw, ShieldCheck, Sparkles, Sun } from "lucide-react";
import { ChatComposer } from "@/apps/chat/ChatComposer";
import { ChatMessageItem } from "@/apps/chat/ChatMessageItem";
import { HitlApprovalCard } from "@/apps/chat/HitlApprovalCard";
import { ServiceHealthStrip } from "@/components/layout/ServiceHealthStrip";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { chatService } from "@/services/chatService";
import type { ApprovalAction, ChatMessage, ToolCallApprovalRequest } from "@/types/chat";
import type { ServiceHealth } from "@/types/health";

const QUICK_PROMPTS = [
  "What is the weather forecast for Bengaluru?",
  "Calculate (125 * 4) + sqrt(144)",
  "Compare the weather forecast in London and Tokyo",
  "Calculate 1000 * (1.08 ^ 5) with 2 decimal precision",
];

interface ChatAppProps {
  services: ServiceHealth[];
  darkMode: boolean;
  onToggleTheme: () => void;
}

export function ChatApp({ services, darkMode, onToggleTheme }: ChatAppProps) {
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [prompt, setPrompt] = useState("");
  const [useStreaming, setUseStreaming] = useState(true);
  const [busy, setBusy] = useState(false);
  const [pendingApprovals, setPendingApprovals] = useState<ToolCallApprovalRequest[]>([]);
  const [submittingApproval, setSubmittingApproval] = useState<string | null>(null);
  const [errorBanner, setErrorBanner] = useState<string | null>(null);
  const [nowMs, setNowMs] = useState(() => Date.now());
  const abortControllerRef = useRef<AbortController | null>(null);
  const scrollAnchorRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    void initNewSession();
  }, []);

  useEffect(() => {
    scrollAnchorRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages, pendingApprovals]);

  useEffect(() => {
    if (pendingApprovals.length === 0) return;
    const timer = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [pendingApprovals.length]);

  useEffect(() => {
    if (!conversationId || !busy) return;
    const poller = window.setInterval(() => {
      void chatService
        .listApprovals(conversationId)
        .then((items) => setPendingApprovals(items))
        .catch(() => {});
    }, 1500);
    return () => window.clearInterval(poller);
  }, [conversationId, busy]);

  async function initNewSession() {
    setErrorBanner(null);
    setPendingApprovals([]);
    try {
      const id = await chatService.createSession();
      setConversationId(id);
    } catch (err) {
      setConversationId(null);
      setErrorBanner(err instanceof Error ? err.message : "Unable to initialize chat session.");
    }
  }

  async function handleResetSession() {
    abortControllerRef.current?.abort();
    if (conversationId) {
      await chatService.deleteSession(conversationId).catch(() => {});
    }
    setMessages([]);
    setBusy(false);
    await initNewSession();
  }

  async function handleSend(textOverride?: string) {
    const text = (textOverride ?? prompt).trim();
    if (!text || busy) return;

    setErrorBanner(null);
    if (!textOverride) setPrompt("");

    const userMsgId = crypto.randomUUID();
    const assistantMsgId = crypto.randomUUID();
    const nowIso = new Date().toISOString();

    setMessages((prev) => [
      ...prev,
      { id: userMsgId, role: "user", content: text, createdAt: nowIso },
      {
        id: assistantMsgId,
        role: "assistant",
        content: "",
        status: "streaming",
        tools: [],
        createdAt: nowIso,
      },
    ]);
    setBusy(true);

    if (!useStreaming) {
      try {
        const res = await chatService.sendRest(text, conversationId);
        setConversationId(res.conversationId);
        setMessages((prev) =>
          prev.map((m) =>
            m.id === assistantMsgId
              ? {
                  ...m,
                  content: res.content || "(empty response)",
                  status: res.abortedByHuman ? "aborted" : res.blockedByGuardrail ? "blocked" : "ok",
                  durationMs: res.durationMs,
                  tools: res.toolExecutions.map((t) => ({
                    id: t.toolCallId,
                    name: t.toolName,
                    phase: "COMPLETED",
                  })),
                }
              : m
          )
        );
      } catch (err) {
        const msg = err instanceof Error ? err.message : "Chat request failed.";
        setMessages((prev) => prev.map((m) => (m.id === assistantMsgId ? { ...m, content: msg, status: "error" } : m)));
      } finally {
        setBusy(false);
        setPendingApprovals([]);
      }
      return;
    }

    const controller = new AbortController();
    abortControllerRef.current = controller;
    const startedAt = performance.now();

    try {
      await chatService.sendStream(
        text,
        conversationId,
        {
          onSession: (id) => setConversationId(id),
          onToken: (token) => {
            setMessages((prev) =>
              prev.map((m) => (m.id === assistantMsgId ? { ...m, content: `${m.content}${token}` } : m))
            );
          },
          onTool: (tool) => {
            setMessages((prev) =>
              prev.map((m) => {
                if (m.id !== assistantMsgId) return m;
                const existing = m.tools ?? [];
                const idx = existing.findIndex((item) => item.id === tool.id);
                const nextTools =
                  idx >= 0 ? existing.map((item, i) => (i === idx ? tool : item)) : [...existing, tool];
                return { ...m, tools: nextTools };
              })
            );
          },
          onApprovalRequired: (req) => {
            setPendingApprovals((prev) => (prev.some((p) => p.toolCallId === req.toolCallId) ? prev : [...prev, req]));
          },
          onApprovalResolved: (resolved) => {
            setPendingApprovals((prev) => prev.filter((p) => p.toolCallId !== resolved.toolCallId));
          },
          onAborted: (msg) => {
            setPendingApprovals([]);
            setMessages((prev) =>
              prev.map((m) =>
                m.id === assistantMsgId
                  ? { ...m, content: m.content ? `${m.content}\n\n${msg}` : msg, status: "aborted" }
                  : m
              )
            );
          },
          onError: (msg) => {
            setMessages((prev) =>
              prev.map((m) =>
                m.id === assistantMsgId
                  ? { ...m, content: m.content ? `${m.content}\n\n${msg}` : msg, status: "blocked" }
                  : m
              )
            );
          },
          onDone: () => {
            const elapsed = Math.round(performance.now() - startedAt);
            setPendingApprovals([]);
            setMessages((prev) =>
              prev.map((m) =>
                m.id === assistantMsgId
                  ? {
                      ...m,
                      content: m.content || "(completed with no text output)",
                      status: m.status === "streaming" ? "ok" : m.status,
                      durationMs: elapsed,
                    }
                  : m
              )
            );
          },
        },
        controller.signal
      );
    } catch (err) {
      if (!(err instanceof DOMException && err.name === "AbortError")) {
        const msg = err instanceof Error ? err.message : "Streaming chat failed.";
        setMessages((prev) => prev.map((m) => (m.id === assistantMsgId ? { ...m, content: msg, status: "error" } : m)));
      }
    } finally {
      setBusy(false);
      setPendingApprovals([]);
      abortControllerRef.current = null;
    }
  }

  async function handleApprovalDecision(req: ToolCallApprovalRequest, action: ApprovalAction) {
    if (!conversationId) return;
    setSubmittingApproval(req.toolCallId);
    setErrorBanner(null);
    try {
      await chatService.submitApproval(conversationId, req.toolCallId, action);
      setPendingApprovals((prev) => prev.filter((item) => item.toolCallId !== req.toolCallId));
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : "Failed to submit HITL decision.");
    } finally {
      setSubmittingApproval(null);
    }
  }

  return (
    <div className="flex h-screen flex-col bg-background text-foreground">
      <header className="shrink-0 border-b border-border bg-card/80 backdrop-blur">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-3 px-4 py-2.5">
          <div className="flex items-center gap-3">
            <div className="flex size-8 items-center justify-center rounded-lg border border-primary/30 bg-primary/10 text-primary">
              <Bot className="size-4" />
            </div>
            <div>
              <h1 className="text-sm font-semibold tracking-tight">boot-agent Chat</h1>
              <p className="text-[11px] text-muted-foreground">
                {conversationId ? "Session active" : "Initializing session…"}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <ServiceHealthStrip services={services} />
            <Button variant="outline" size="sm" onClick={() => void handleResetSession()}>
              <RefreshCw className="size-3.5" />
              New Chat
            </Button>
            <Button variant="outline" size="icon" onClick={onToggleTheme} aria-label="Toggle theme">
              {darkMode ? <Sun className="size-3.5" /> : <Moon className="size-3.5" />}
            </Button>
          </div>
        </div>
      </header>

      <div className="mx-auto flex min-h-0 w-full max-w-6xl flex-1 gap-5 px-4 py-4">
        <main className="flex min-h-0 flex-1 flex-col">
          {errorBanner && (
            <Alert variant="destructive" className="mb-3 shrink-0">
              <AlertTriangle className="size-4" />
              <AlertTitle>Session / Request Error</AlertTitle>
              <AlertDescription>{errorBanner}</AlertDescription>
            </Alert>
          )}

          <div className="min-h-0 flex-1 overflow-y-auto pr-1">
            <div className="mx-auto flex max-w-4xl flex-col gap-4 pb-6">
              {messages.length === 0 && (
                <div className="mt-8 flex flex-col items-center justify-center gap-4 rounded-2xl border border-dashed border-border bg-card/40 px-6 py-12 text-center">
                  <div className="flex size-11 items-center justify-center rounded-xl border border-primary/30 bg-primary/10 text-primary">
                    <Sparkles className="size-5" />
                  </div>
                  <div className="space-y-1.5">
                    <h2 className="text-base font-semibold">boot-agent Assistant</h2>
                    <p className="max-w-lg text-xs text-muted-foreground">
                      Ask about service directories, live weather forecasts, or diagnostics. Actions that modify state
                      will prompt you inline for confirmation.
                    </p>
                  </div>
                  <div className="flex max-w-2xl flex-wrap justify-center gap-2 pt-2">
                    {QUICK_PROMPTS.map((q) => (
                      <Button
                        key={q}
                        type="button"
                        variant="secondary"
                        size="sm"
                        className="h-auto whitespace-normal py-1.5 text-left text-xs"
                        onClick={() => void handleSend(q)}
                      >
                        {q}
                      </Button>
                    ))}
                  </div>
                </div>
              )}

              {messages.map((message) => (
                <ChatMessageItem key={message.id} message={message} />
              ))}

              {pendingApprovals.map((req) => (
                <HitlApprovalCard
                  key={req.toolCallId}
                  request={req}
                  nowMs={nowMs}
                  submitting={submittingApproval === req.toolCallId}
                  onDecision={(action) => void handleApprovalDecision(req, action)}
                />
              ))}
              <div ref={scrollAnchorRef} />
            </div>
          </div>

          <div className="mx-auto w-full max-w-4xl shrink-0 pt-3">
            <ChatComposer
              prompt={prompt}
              busy={busy}
              streaming={useStreaming}
              onPromptChange={setPrompt}
              onStreamingChange={setUseStreaming}
              onSubmit={() => void handleSend()}
            />
          </div>
        </main>

        <aside className="hidden w-72 shrink-0 flex-col gap-3 lg:flex">
          <div className="rounded-xl border border-border bg-card p-4">
            <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
              <ShieldCheck className="size-4 text-emerald-400" />
              Assistant Overview
            </div>
            <div className="mt-3 space-y-2.5 text-xs text-muted-foreground">
              <div className="rounded-lg border border-border/70 bg-background/60 p-2.5">
                <p className="font-medium text-zinc-200">Automatic Lookups</p>
                <p className="mt-0.5 text-[11px]">
                  Informational queries (service catalog, weather, diagnostics) run seamlessly.
                </p>
              </div>
              <div className="rounded-lg border border-border/70 bg-background/60 p-2.5">
                <p className="font-medium text-zinc-200">Interactive Confirmation</p>
                <p className="mt-0.5 text-[11px]">
                  Action requests pause and prompt you to Allow Once, Allow for Session, Deny, or Abort.
                </p>
              </div>
              <div className="rounded-lg border border-border/70 bg-background/60 p-2.5">
                <p className="font-medium text-zinc-200">Safe Timeout</p>
                <p className="mt-0.5 text-[11px]">
                  Unanswered prompts never execute the action and complete safely with a timeout message.
                </p>
              </div>
            </div>
          </div>
        </aside>
      </div>
    </div>
  );
}
