import { Bot, Clock, User, Wrench } from "lucide-react";
import { MarkdownRenderer } from "@/components/markdown/MarkdownRenderer";
import { Badge } from "@/components/ui/badge";
import type { ChatMessage } from "@/types/chat";

export function ChatMessageItem({ message }: { message: ChatMessage }) {
  const isUser = message.role === "user";
  const isErrorLike =
    message.status === "blocked" || message.status === "aborted" || message.status === "error";

  if (isUser) {
    return (
      <div className="flex justify-end gap-3">
        <div className="max-w-[82%] rounded-2xl rounded-tr-sm border border-primary/25 bg-primary/15 px-4 py-2.5 text-sm leading-relaxed text-foreground">
          <div className="whitespace-pre-wrap break-words">{message.content}</div>
        </div>
        <div className="mt-0.5 flex size-7 shrink-0 items-center justify-center rounded-lg border border-primary/30 bg-primary/15 text-primary">
          <User className="size-3.5" />
        </div>
      </div>
    );
  }

  return (
    <div className="flex items-start gap-3">
      <div className="mt-0.5 flex size-7 shrink-0 items-center justify-center rounded-lg border border-border bg-card text-primary">
        <Bot className="size-3.5" />
      </div>
      <div
        className={`min-w-0 flex-1 rounded-2xl rounded-tl-sm px-4 py-3 ${
          isErrorLike
            ? "border border-destructive/40 bg-destructive/10 text-destructive"
            : "border border-border bg-card/85 text-foreground"
        }`}
      >
        {message.tools && message.tools.length > 0 && (
          <div className="mb-2.5 flex flex-wrap gap-1.5 border-b border-border/60 pb-2">
            {message.tools.map((tool) => (
              <Badge
                key={tool.id}
                variant={tool.phase === "COMPLETED" ? "success" : "warning"}
                className="font-mono text-[10px]"
              >
                <Wrench className="size-2.5" />
                {tool.name} · {tool.phase === "COMPLETED" ? "done" : "running"}
              </Badge>
            ))}
          </div>
        )}

        {message.content ? (
          isErrorLike ? (
            <div className="whitespace-pre-wrap break-words text-sm leading-relaxed">{message.content}</div>
          ) : (
            <MarkdownRenderer content={message.content} />
          )
        ) : (
          <div className="flex items-center gap-2 text-xs text-muted-foreground">
            <span className="size-2 animate-pulse rounded-full bg-primary" />
            Thinking…
          </div>
        )}

        {message.durationMs !== undefined && (
          <div className="mt-2.5 flex items-center gap-1.5 border-t border-border/50 pt-2 font-mono text-[11px] text-muted-foreground">
            <Clock className="size-3" />
            {message.durationMs} ms
          </div>
        )}
      </div>
    </div>
  );
}
