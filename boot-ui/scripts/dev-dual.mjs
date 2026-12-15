import { spawn } from "node:child_process";
import path from "node:path";
import process from "node:process";

const viteBin = path.resolve(import.meta.dirname, "../node_modules/vite/bin/vite.js");
const extraArgs = process.argv.slice(2);

function startSurface(name, mode) {
  const child = spawn(process.execPath, [viteBin, "--mode", mode, ...extraArgs], {
    stdio: "inherit",
    env: process.env,
  });

  child.on("exit", (code, signal) => {
    if (shuttingDown) return;
    const detail = signal ? `signal ${signal}` : `exit code ${code ?? 0}`;
    console.error(`[boot-ui] ${name} (${mode}) exited unexpectedly (${detail}). Stopping remaining surfaces.`);
    shutdown(code ?? 1);
  });

  return child;
}

let shuttingDown = false;
const children = [
  startSurface("Chat UI (:3000)", "chat"),
  startSurface("Query Console (:5173)", "query"),
];

function shutdown(exitCode = 0) {
  if (shuttingDown) return;
  shuttingDown = true;
  for (const child of children) {
    if (!child.killed) {
      child.kill("SIGTERM");
    }
  }
  setTimeout(() => process.exit(exitCode), 150);
}

process.on("SIGINT", () => shutdown(0));
process.on("SIGTERM", () => shutdown(0));
