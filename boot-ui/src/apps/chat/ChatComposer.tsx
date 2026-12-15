import { Send } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";

interface ChatComposerProps {
  prompt: string;
  busy: boolean;
  streaming: boolean;
  onPromptChange: (value: string) => void;
  onStreamingChange: (value: boolean) => void;
  onSubmit: () => void;
}

export function ChatComposer({
  prompt,
  busy,
  streaming,
  onPromptChange,
  onStreamingChange,
  onSubmit,
}: ChatComposerProps) {
  return (
    <form
      className="rounded-2xl border border-border bg-card p-3 shadow-xl"
      onSubmit={(e) => {
        e.preventDefault();
        onSubmit();
      }}
    >
      <Textarea
        rows={2}
        maxLength={2000}
        value={prompt}
        onChange={(e) => onPromptChange(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter" && !e.shiftKey) {
            e.preventDefault();
            onSubmit();
          }
        }}
        placeholder="Ask boot-agent for live weather forecasts or mathematical calculations…"
        className="min-h-12 resize-none border-0 bg-transparent px-1 py-1 text-sm shadow-none focus-visible:ring-0"
      />
      <div className="mt-2 flex flex-wrap items-center justify-between gap-3 border-t border-border/60 pt-2.5">
        <div className="flex items-center gap-4 text-xs text-muted-foreground">
          <label className="flex cursor-pointer items-center gap-2">
            <Switch checked={streaming} onCheckedChange={onStreamingChange} />
            <span>SSE Stream</span>
          </label>
          <span className="font-mono text-[11px]">{prompt.length}/2000</span>
        </div>
        <Button type="submit" size="sm" disabled={busy || !prompt.trim()} className="px-4">
          <Send className="size-3.5" />
          Send
        </Button>
      </div>
    </form>
  );
}
