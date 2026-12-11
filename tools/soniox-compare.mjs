#!/usr/bin/env node
/**
 * Compare Soniox real-time settings on a recorded audio file.
 *
 * Converts any input format to 16 kHz mono PCM16 with ffmpeg, streams it over
 * the real-time WebSocket like the app does, and prints one transcript per
 * preset run. No dependencies: uses the WebSocket built into Node 22+.
 *
 *   node tools/soniox-compare.mjs sample.wav --lang hu --repeat 2
 *   node tools/soniox-compare.mjs sample.wav --preset conservative --set endpoint_sensitivity=-0.5
 *
 * Token: SONIOX_API_KEY env var, or soniox.token in local.properties.
 */

import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";

const ENDPOINT = "wss://stt-rt.soniox.com/transcribe-websocket";
const MODEL = "stt-rt-v6";
const SAMPLE_RATE = 16000;
const CHUNK_BYTES = 3200; // 100 ms
const CHUNK_MS = 100;

const PRESETS = {
  // What the app ships: no endpoints at all, the session ends on stop.
  "endpoints-off": {
    enable_endpoint_detection: false,
  },
  // Endpoints on, but as reluctant as the API allows.
  conservative: {
    enable_endpoint_detection: true,
    endpoint_latency_adjustment_level: 0,
    endpoint_sensitivity: -0.8,
    max_endpoint_delay_ms: 3000,
  },
  // Soniox defaults (semantic endpointing at 2 s).
  balanced: {
    enable_endpoint_detection: true,
    endpoint_latency_adjustment_level: 0,
    endpoint_sensitivity: 0,
    max_endpoint_delay_ms: 2000,
  },
  // The old app setting: force an endpoint half a second after speech stops.
  aggressive: {
    enable_endpoint_detection: true,
    max_endpoint_delay_ms: 500,
  },
};

function parseArgs(argv) {
  const files = [];
  const options = {
    repeat: 1,
    presets: Object.keys(PRESETS),
    lang: "hu",
    terms: [],
    overrides: {},
    fast: false,
    out: null,
    token: process.env.SONIOX_API_KEY || readLocalToken(),
  };

  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    const next = () => {
      const value = argv[++i];
      if (value === undefined) fail(`Missing value for ${arg}`);
      return value;
    };
    switch (arg) {
      case "--repeat": options.repeat = Number(next()); break;
      case "--preset": options.presets = next().split(",").map((p) => p.trim()); break;
      case "--lang": options.lang = next(); break;
      case "--terms": options.terms = next().split(",").map((t) => t.trim()).filter(Boolean); break;
      case "--set": {
        const [key, ...rest] = next().split("=");
        if (!key || rest.length === 0) fail("--set expects key=value");
        options.overrides[key] = parseValue(rest.join("="));
        break;
      }
      case "--fast": options.fast = true; break;
      case "--out": options.out = next(); break;
      case "--help": case "-h": usage(); process.exit(0); break;
      default:
        if (arg.startsWith("-")) fail(`Unknown option ${arg}`);
        files.push(arg);
    }
  }

  if (files.length === 0) {
    usage();
    process.exit(1);
  }
  if (!options.token) fail("No Soniox token: set SONIOX_API_KEY or soniox.token in local.properties");
  if (!Number.isFinite(options.repeat) || options.repeat < 1) fail("--repeat must be >= 1");
  for (const name of options.presets) {
    if (!PRESETS[name]) fail(`Unknown preset ${name}. Known: ${Object.keys(PRESETS).join(", ")}`);
  }

  return { files, options };
}

function parseValue(raw) {
  if (raw === "true") return true;
  if (raw === "false") return false;
  if (raw !== "" && !Number.isNaN(Number(raw))) return Number(raw);
  try {
    return JSON.parse(raw);
  } catch {
    return raw;
  }
}

function readLocalToken() {
  try {
    const text = readFileSync(new URL("../local.properties", import.meta.url), "utf8");
    const match = text.match(/^\s*soniox\.token\s*=\s*(\S+)\s*$/m);
    return match ? match[1] : "";
  } catch {
    return "";
  }
}

function usage() {
  console.log(`Usage: node tools/soniox-compare.mjs <audio> [options]

Options:
  --repeat N            Run each preset N times (default 1)
  --preset a,b          Presets to run (default: all)
  --lang xx,yy          language_hints values (default hu)
  --terms a,b           context.terms
  --set key=value       Override a config field for every preset (repeatable)
  --fast                Send audio as fast as possible instead of real time
  --out file.md         Also write the results as markdown

Presets: ${Object.keys(PRESETS).join(", ")}`);
}

function fail(message) {
  console.error(message);
  process.exit(1);
}

function toPcm16kMono(file) {
  const dir = mkdtempSync(join(tmpdir(), "soniox-"));
  const wav = join(dir, "audio.wav");
  try {
    execFileSync(
      "ffmpeg",
      ["-y", "-loglevel", "error", "-i", file, "-ac", "1", "-ar", String(SAMPLE_RATE), "-f", "wav", wav],
      { stdio: ["ignore", "ignore", "pipe"] },
    );
  } catch (error) {
    const stderr = error.stderr?.toString().trim();
    fail(`ffmpeg could not read ${file}${stderr ? `:\n${stderr}` : ""}`);
  }
  return readPcm(wav);
}

function readPcm(wavPath) {
  const buffer = readFileSync(wavPath);
  if (buffer.toString("ascii", 0, 4) !== "RIFF" || buffer.toString("ascii", 8, 12) !== "WAVE") {
    fail("Converted file is not a WAV");
  }

  let offset = 12;
  let channels = 0;
  let bits = 0;
  let rate = 0;
  while (offset + 8 <= buffer.length) {
    const id = buffer.toString("ascii", offset, offset + 4);
    const size = buffer.readUInt32LE(offset + 4);
    const body = offset + 8;
    if (id === "fmt ") {
      channels = buffer.readUInt16LE(body + 2);
      rate = buffer.readUInt32LE(body + 4);
      bits = buffer.readUInt16LE(body + 14);
    } else if (id === "data") {
      if (channels !== 1 || bits !== 16 || rate !== SAMPLE_RATE) {
        fail(`Expected 16 kHz mono PCM16, got ${rate} Hz ${channels}ch ${bits}-bit`);
      }
      return buffer.subarray(body, body + size);
    }
    offset = body + size + (size % 2);
  }
  fail("No data chunk in the converted WAV");
}

function buildConfig(options, preset) {
  const config = {
    model: MODEL,
    audio_format: "pcm_s16le",
    sample_rate: SAMPLE_RATE,
    num_channels: 1,
    client_reference_id: `soniox-compare/${preset}`,
  };
  if (options.lang) {
    config.language_hints = options.lang.split(",").map((lang) => lang.trim()).filter(Boolean);
  }
  if (options.terms.length) config.context = { terms: options.terms };
  Object.assign(config, PRESETS[preset], options.overrides);
  return config;
}

function transcribe(pcm, options, preset) {
  return new Promise((resolveRun) => {
    const config = buildConfig(options, preset);
    const started = Date.now();
    const socket = new WebSocket(ENDPOINT, ["soniox-api-key", options.token]);

    let finalText = "";
    let partialText = "";
    let finished = false;
    let failure = null;
    let audioEnded = false;
    let sendTimer = null;

    const finish = () => {
      if (finished) return;
      finished = true;
      clearInterval(sendTimer);
      try {
        socket.close();
      } catch {
        // Already closed.
      }
      resolveRun({
        preset,
        config,
        text: finalText.trim(),
        partial: partialText.trim(),
        ms: Date.now() - started,
        error: failure,
      });
    };

    socket.addEventListener("open", () => {
      socket.send(JSON.stringify(config));

      let offset = 0;
      const sendNext = () => {
        if (finished) return;
        if (offset < pcm.length) {
          const end = Math.min(offset + CHUNK_BYTES, pcm.length);
          socket.send(pcm.subarray(offset, end));
          offset = end;
          return;
        }
        if (!audioEnded) {
          audioEnded = true;
          clearInterval(sendTimer);
          socket.send(JSON.stringify({ type: "finalize" }));
          setTimeout(() => {
            if (!finished) socket.send("");
          }, 300);
          setTimeout(finish, 15000);
        }
      };

      if (options.fast) {
        const pump = () => {
          if (finished) return;
          while (offset < pcm.length && socket.bufferedAmount < 1_000_000) {
            const end = Math.min(offset + CHUNK_BYTES, pcm.length);
            socket.send(pcm.subarray(offset, end));
            offset = end;
          }
          if (offset < pcm.length) setTimeout(pump, 5);
          else if (!audioEnded) {
            audioEnded = true;
            socket.send(JSON.stringify({ type: "finalize" }));
            setTimeout(() => {
              if (!finished) socket.send("");
            }, 300);
            setTimeout(finish, 15000);
          }
        };
        pump();
      } else {
        sendTimer = setInterval(sendNext, CHUNK_MS);
        sendNext();
      }
    });

    socket.addEventListener("message", (event) => {
      if (typeof event.data !== "string") return;
      let message;
      try {
        message = JSON.parse(event.data);
      } catch {
        return;
      }
      if (message.error_code) {
        failure = `${message.error_code} ${message.error_type ?? ""} ${message.error_message ?? ""}`.trim();
        finish();
        return;
      }
      let nonFinal = "";
      for (const token of message.tokens ?? []) {
        const text = token.text ?? "";
        if (text.startsWith("<") && text.endsWith(">")) continue;
        if (token.is_final) finalText += text;
        else nonFinal += text;
      }
      partialText = finalText + nonFinal;
      if (message.finished) finish();
    });

    socket.addEventListener("error", () => {
      failure = failure ?? "WebSocket error";
      finish();
    });

    socket.addEventListener("close", () => {
      if (!finished) {
        failure = failure ?? "Connection closed before the finished response";
        finish();
      }
    });
  });
}

function markdown(results) {
  const lines = ["# Soniox setting comparison", ""];
  for (const result of results) {
    lines.push(`## ${result.file} — ${result.preset} (run ${result.run})`, "");
    lines.push("```json", JSON.stringify(result.config), "```", "");
    lines.push(result.error ? `**Error:** ${result.error}` : result.text || "_(empty transcript)_");
    lines.push("", `_${result.ms} ms_`, "");
  }
  return lines.join("\n");
}

async function main() {
  const { files, options } = parseArgs(process.argv.slice(2));
  const results = [];

  for (const file of files) {
    const absolute = resolve(file);
    const pcm = toPcm16kMono(absolute);
    console.log(`\n=== ${absolute} (${(pcm.length / 32000).toFixed(1)} s) ===`);

    for (const preset of options.presets) {
      for (let run = 1; run <= options.repeat; run++) {
        const result = await transcribe(pcm, options, preset);
        result.file = absolute;
        result.run = run;
        results.push(result);

        console.log(`\n--- ${preset} (run ${run}) ${result.ms} ms ---`);
        if (result.error) console.log(`ERROR: ${result.error}`);
        else console.log(result.text || "(empty transcript)");
      }
    }
  }

  if (options.out) {
    writeFileSync(resolve(options.out), markdown(results), "utf8");
    console.log(`\nWrote ${options.out}`);
  }
}

main().catch((error) => fail(error?.stack ?? String(error)));
