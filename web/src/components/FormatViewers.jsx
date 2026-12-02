import React, { useMemo, useState } from "react";

function detectMagicSignature(bytes) {
  if (!bytes || bytes.length < 4) return "Short binary stream";
  const b0 = bytes[0], b1 = bytes[1], b2 = bytes[2], b3 = bytes[3];
  if (b0 === 0x25 && b1 === 0x50 && b2 === 0x44 && b3 === 0x46) return "PDF Document (%PDF)";
  if (b0 === 0x89 && b1 === 0x50 && b2 === 0x4e && b3 === 0x47) return "PNG Raster Image";
  if (b0 === 0xff && b1 === 0xd8 && b2 === 0xff) return "JPEG / JFIF Image";
  if (b0 === 0x50 && b1 === 0x4b && b2 === 0x03 && b3 === 0x04) return "ZIP / OpenXML / APK Container";
  if (b0 === 0x1f && b1 === 0x8b) return "GZIP Compressed Archive";
  if (b0 === 0x7f && b1 === 0x45 && b2 === 0x4c && b3 === 0x46) return "ELF Native Binary";
  if (b0 === 0x4d && b1 === 0x5a) return "MZ / PE Executable";
  if (bytes.length >= 16) {
    const headStr = new TextDecoder().decode(bytes.slice(0, 15));
    if (headStr === "SQLite format 3") return "SQLite 3 Database";
  }
  return `Raw Binary (${[b0, b1, b2, b3].map((x) => x.toString(16).padStart(2, "0").toUpperCase()).join(" ")})`;
}

/**
 * Pure zero-dependency ZIP Central Directory parser for inspecting .zip/.docx/.xlsx/.apk inside RAM.
 */
function inspectZipCentralDirectory(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let eocdOffset = -1;
  const minOffset = Math.max(0, bytes.length - 65557);
  for (let i = bytes.length - 22; i >= minOffset; i--) {
    if (view.getUint32(i, true) === 0x06054b50) {
      eocdOffset = i;
      break;
    }
  }
  if (eocdOffset < 0) return [];
  const totalEntries = view.getUint16(eocdOffset + 10, true);
  let cdOffset = view.getUint32(eocdOffset + 16, true);
  const decoder = new TextDecoder();
  const entries = [];
  for (let n = 0; n < totalEntries && cdOffset + 46 <= bytes.length && entries.length < 300; n++) {
    if (view.getUint32(cdOffset, true) !== 0x02014b50) break;
    const compSize = view.getUint32(cdOffset + 20, true);
    const uncompSize = view.getUint32(cdOffset + 24, true);
    const nameLen = view.getUint16(cdOffset + 28, true);
    const extraLen = view.getUint16(cdOffset + 30, true);
    const commentLen = view.getUint16(cdOffset + 32, true);
    const name = decoder.decode(bytes.slice(cdOffset + 46, cdOffset + 46 + nameLen));
    entries.push({
      name,
      compSize,
      uncompSize,
      isDir: name.endsWith("/")
    });
    cdOffset += 46 + nameLen + extraLen + commentLen;
  }
  return entries;
}

function parseCsvRows(text) {
  return text
    .split(/\r?\n/)
    .slice(0, 300)
    .filter((l) => l.trim().length > 0)
    .map((line) => {
      const cells = [];
      let cur = "";
      let inQuotes = false;
      for (const ch of line) {
        if (ch === '"') inQuotes = !inQuotes;
        else if ((ch === "," || ch === "\t") && !inQuotes) {
          cells.push(cur.trim());
          cur = "";
        } else {
          cur += ch;
        }
      }
      cells.push(cur.trim());
      return cells;
    });
}

export function UniversalFormatBody({ viewer }) {
  const [binaryMode, setBinaryMode] = useState("hex");
  const kind = viewer.kind;
  const text = viewer.text;
  const bytes = viewer.bytes;

  const formattedJson = useMemo(() => {
    if (kind !== "json" || !text) return "";
    try {
      return JSON.stringify(JSON.parse(text), null, 2);
    } catch {
      return text;
    }
  }, [kind, text]);

  const csvRows = useMemo(() => {
    if (kind !== "csv" || !text) return [];
    return parseCsvRows(text);
  }, [kind, text]);

  const zipEntries = useMemo(() => {
    if (kind !== "archive" || !bytes) return [];
    return inspectZipCentralDirectory(bytes);
  }, [kind, bytes]);

  const hexDump = useMemo(() => {
    if (!bytes || (kind !== "file" && binaryMode !== "hex")) return "";
    const cap = Math.min(bytes.length, 8192);
    const lines = [];
    for (let off = 0; off < cap; off += 16) {
      const slice = bytes.slice(off, Math.min(off + 16, cap));
      const hex = Array.from(slice, (b) => b.toString(16).padStart(2, "0").toUpperCase()).join(" ").padEnd(47, " ");
      const ascii = Array.from(slice, (b) => (b >= 32 && b <= 126 ? String.fromCharCode(b) : ".")).join("");
      lines.push(`${off.toString(16).padStart(6, "0").toUpperCase()} | ${hex} | ${ascii}`);
    }
    return lines.join("\n");
  }, [bytes, kind, binaryMode]);

  const printableStrings = useMemo(() => {
    if (!bytes || kind !== "file") return [];
    const cap = Math.min(bytes.length, 128 * 1024);
    let raw = "";
    for (let i = 0; i < cap; i++) {
      const b = bytes[i];
      raw += b >= 32 && b <= 126 ? String.fromCharCode(b) : "\n";
    }
    return raw.split("\n").map((s) => s.trim()).filter((s) => s.length >= 5).slice(0, 200);
  }, [bytes, kind]);

  if (kind === "photo" && viewer.url) {
    return (
      <img
        src={viewer.url}
        alt={viewer.item.name}
        style={{ maxWidth: "100%", maxHeight: "65vh", borderRadius: 14, display: "block", margin: "0 auto" }}
      />
    );
  }
  if (kind === "video" && viewer.url) {
    return <video src={viewer.url} controls autoPlay={false} style={{ width: "100%", maxHeight: "65vh", borderRadius: 14 }} />;
  }
  if (kind === "audio" && viewer.url) {
    return <audio src={viewer.url} controls style={{ width: "100%" }} />;
  }
  if (kind === "pdf" && viewer.url) {
    return <iframe title={viewer.item.name} src={viewer.url} style={{ width: "100%", height: "65vh", border: "none", borderRadius: 12 }} />;
  }
  if (kind === "json") {
    return (
      <pre className="terminal-box" style={{ maxHeight: "65vh", overflow: "auto", color: "#93c5fd" }}>
        {formattedJson}
      </pre>
    );
  }
  if (kind === "csv" && csvRows.length > 0) {
    return (
      <div style={{ maxHeight: "65vh", overflow: "auto", border: "1px solid var(--border)", borderRadius: 12 }}>
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
          <thead>
            <tr style={{ background: "var(--primary-soft)", textAlign: "left" }}>
              {csvRows[0].map((cell, i) => (
                <th key={i} style={{ padding: "8px 10px", borderBottom: "1px solid var(--border)" }}>{cell}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {csvRows.slice(1).map((row, r) => (
              <tr key={r} style={{ borderBottom: "1px solid var(--border)" }}>
                {row.map((cell, c) => (
                  <td key={c} style={{ padding: "7px 10px" }}>{cell}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    );
  }
  if (kind === "archive") {
    return (
      <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
        <div className="pill pill-indigo" style={{ alignSelf: "flex-start" }}>
          In-Memory ZIP/Container Directory · {zipEntries.length} entry(ies)
        </div>
        {zipEntries.length === 0 ? (
          <pre className="terminal-box" style={{ maxHeight: "55vh", overflow: "auto" }}>{hexDump}</pre>
        ) : (
          <div style={{ maxHeight: "58vh", overflowY: "auto", display: "flex", flexDirection: "column", gap: 6 }}>
            {zipEntries.map((ent, idx) => (
              <div
                key={`${ent.name}_${idx}`}
                style={{
                  display: "flex",
                  justifyContent: "space-between",
                  padding: "8px 12px",
                  background: "var(--surface-alt)",
                  borderRadius: 10,
                  fontSize: 12
                }}
              >
                <span className="mono">{ent.name}</span>
                <span style={{ color: "var(--text-muted)" }}>{ent.isDir ? "DIR" : `${ent.uncompSize} B`}</span>
              </div>
            ))}
          </div>
        )}
      </div>
    );
  }
  if (text !== null) {
    const lines = text.split(/\r?\n/).slice(0, 1200);
    return (
      <pre className="terminal-box" style={{ maxHeight: "65vh", overflow: "auto", whiteSpace: "pre" }}>
        {lines.map((ln, idx) => `${String(idx + 1).padStart(4, " ")} | ${ln}`).join("\n")}
      </pre>
    );
  }

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: 8 }}>
        <span className="pill pill-indigo">{detectMagicSignature(bytes)}</span>
        <div style={{ display: "flex", gap: 6 }}>
          <button
            className={`site-nav-btn ${binaryMode === "hex" ? "active" : ""}`}
            onClick={() => setBinaryMode("hex")}
          >
            Hex + ASCII
          </button>
          <button
            className={`site-nav-btn ${binaryMode === "strings" ? "active" : ""}`}
            onClick={() => setBinaryMode("strings")}
          >
            Strings ({printableStrings.length})
          </button>
        </div>
      </div>
      <pre className="terminal-box" style={{ maxHeight: "56vh", overflow: "auto" }}>
        {binaryMode === "hex" ? hexDump : printableStrings.join("\n") || "No printable ASCII runs found."}
      </pre>
    </div>
  );
}
