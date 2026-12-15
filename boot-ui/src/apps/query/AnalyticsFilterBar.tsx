import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import type { LogsQueryFilter, SpanLogsQueryFilter } from "@/types/analytics";

interface LogsFilterBarProps {
  filter: LogsQueryFilter;
  loading: boolean;
  onChange: (next: LogsQueryFilter) => void;
  onRun: () => void;
  onReset: () => void;
}

const selectCls =
  "h-9 w-full rounded-md border border-border bg-background px-2.5 text-xs text-foreground outline-none focus:border-primary";

export function LogsFilterBar({ filter, loading, onChange, onRun, onReset }: LogsFilterBarProps) {
  return (
    <form
      className="grid gap-2.5 sm:grid-cols-2 md:grid-cols-4 lg:grid-cols-7"
      onSubmit={(e) => {
        e.preventDefault();
        onRun();
      }}
    >
      <Input
        value={filter.conversationId ?? ""}
        onChange={(e) => onChange({ ...filter, conversationId: e.target.value })}
        placeholder="Conversation ID"
        className="h-9 text-xs"
      />
      <Input
        value={filter.traceId ?? ""}
        onChange={(e) => onChange({ ...filter, traceId: e.target.value })}
        placeholder="Trace ID"
        className="h-9 text-xs"
      />
      <select
        value={filter.channel ?? ""}
        onChange={(e) => onChange({ ...filter, channel: e.target.value })}
        className={selectCls}
      >
        <option value="">Channel: All</option>
        <option value="REST">REST</option>
        <option value="SSE">SSE</option>
      </select>
      <select
        value={filter.finalStatus ?? ""}
        onChange={(e) => onChange({ ...filter, finalStatus: e.target.value })}
        className={selectCls}
      >
        <option value="">Status: All</option>
        <option value="COMPLETED">COMPLETED</option>
        <option value="BLOCKED_GUARDRAIL">BLOCKED_GUARDRAIL</option>
        <option value="ABORTED_HITL">ABORTED_HITL</option>
        <option value="ERROR">ERROR</option>
      </select>
      <Input
        value={filter.model ?? ""}
        onChange={(e) => onChange({ ...filter, model: e.target.value })}
        placeholder="Model"
        className="h-9 text-xs"
      />
      <Input
        value={filter.toolName ?? ""}
        onChange={(e) => onChange({ ...filter, toolName: e.target.value })}
        placeholder="Tool name"
        className="h-9 text-xs"
      />
      <Input
        value={filter.searchText ?? ""}
        onChange={(e) => onChange({ ...filter, searchText: e.target.value })}
        placeholder="Prompt / response text"
        className="h-9 text-xs"
      />

      <select
        value={filter.blockedByGuardrail === undefined ? "" : String(filter.blockedByGuardrail)}
        onChange={(e) =>
          onChange({
            ...filter,
            blockedByGuardrail: e.target.value === "" ? undefined : e.target.value === "true",
          })
        }
        className={selectCls}
      >
        <option value="">Guardrail: Any</option>
        <option value="true">Blocked Only</option>
        <option value="false">Allowed Only</option>
      </select>
      <select
        value={filter.abortedByHuman === undefined ? "" : String(filter.abortedByHuman)}
        onChange={(e) =>
          onChange({
            ...filter,
            abortedByHuman: e.target.value === "" ? undefined : e.target.value === "true",
          })
        }
        className={selectCls}
      >
        <option value="">HITL Abort: Any</option>
        <option value="true">Aborted Only</option>
        <option value="false">Not Aborted</option>
      </select>
      <select
        value={filter.sortDirection ?? "DESC"}
        onChange={(e) => onChange({ ...filter, sortDirection: e.target.value as "ASC" | "DESC" })}
        className={selectCls}
      >
        <option value="DESC">Sort: Newest</option>
        <option value="ASC">Sort: Oldest</option>
      </select>
      <select
        value={filter.limit ?? 25}
        onChange={(e) => onChange({ ...filter, limit: Number(e.target.value), offset: 0 })}
        className={selectCls}
      >
        <option value={10}>10 / page</option>
        <option value={25}>25 / page</option>
        <option value={50}>50 / page</option>
        <option value={100}>100 / page</option>
      </select>
      <label className="flex h-9 cursor-pointer items-center gap-2 rounded-md border border-border bg-background px-2.5 text-xs text-muted-foreground">
        <input
          type="checkbox"
          checked={Boolean(filter.includeSpans)}
          onChange={(e) => onChange({ ...filter, includeSpans: e.target.checked })}
        />
        Include Spans
      </label>
      <div className="flex gap-2 sm:col-span-2">
        <Button type="submit" size="sm" className="h-9 flex-1" disabled={loading}>
          Run QUERY
        </Button>
        <Button type="button" size="sm" variant="outline" className="h-9" onClick={onReset}>
          Reset
        </Button>
      </div>
    </form>
  );
}

interface SpansFilterBarProps {
  filter: SpanLogsQueryFilter;
  loading: boolean;
  onChange: (next: SpanLogsQueryFilter) => void;
  onRun: () => void;
  onReset: () => void;
}

export function SpansFilterBar({ filter, loading, onChange, onRun, onReset }: SpansFilterBarProps) {
  return (
    <form
      className="grid gap-2.5 sm:grid-cols-2 md:grid-cols-4 lg:grid-cols-7"
      onSubmit={(e) => {
        e.preventDefault();
        onRun();
      }}
    >
      <Input
        value={filter.conversationId ?? ""}
        onChange={(e) => onChange({ ...filter, conversationId: e.target.value })}
        placeholder="Conversation ID"
        className="h-9 text-xs"
      />
      <Input
        value={filter.traceId ?? ""}
        onChange={(e) => onChange({ ...filter, traceId: e.target.value })}
        placeholder="Trace ID"
        className="h-9 text-xs"
      />
      <select
        value={filter.spanType ?? ""}
        onChange={(e) => onChange({ ...filter, spanType: e.target.value })}
        className={selectCls}
      >
        <option value="">Span Type: All</option>
        <option value="CHAT_TURN">CHAT_TURN</option>
        <option value="GUARDRAIL_CHECK">GUARDRAIL_CHECK</option>
        <option value="LLM_CALL">LLM_CALL</option>
        <option value="TOOL_EXECUTION">TOOL_EXECUTION</option>
        <option value="HITL_DECISION">HITL_DECISION</option>
      </select>
      <select
        value={filter.status ?? ""}
        onChange={(e) => onChange({ ...filter, status: e.target.value })}
        className={selectCls}
      >
        <option value="">Status: All</option>
        <option value="COMPLETED">COMPLETED</option>
        <option value="PASSED">PASSED</option>
        <option value="APPROVED">APPROVED</option>
        <option value="BLOCKED">BLOCKED</option>
        <option value="DENIED">DENIED</option>
        <option value="ABORTED">ABORTED</option>
        <option value="ERROR">ERROR</option>
      </select>
      <Input
        value={filter.name ?? ""}
        onChange={(e) => onChange({ ...filter, name: e.target.value })}
        placeholder="Span name"
        className="h-9 text-xs"
      />
      <select
        value={filter.limit ?? 25}
        onChange={(e) => onChange({ ...filter, limit: Number(e.target.value), offset: 0 })}
        className={selectCls}
      >
        <option value={25}>25 / page</option>
        <option value={50}>50 / page</option>
        <option value={100}>100 / page</option>
      </select>
      <div className="flex gap-2">
        <Button type="submit" size="sm" className="h-9 flex-1" disabled={loading}>
          Run QUERY
        </Button>
        <Button type="button" size="sm" variant="outline" className="h-9" onClick={onReset}>
          Reset
        </Button>
      </div>
    </form>
  );
}
