import test from "node:test";
import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";

import {
  encryptToSecuraV2,
  decryptSecuraContainer,
  inspectSecuraContainer,
  inferKind,
  DEFAULT_V2_ITERATIONS
} from "../src/crypto/securaFormat.js";
import {
  createPinVerifier,
  verifyPinAgainstVerifier,
  evaluatePasswordStrength
} from "../src/crypto/vaultCrypto.js";
import {
  evaluateExpression,
  formatCalculatorNumber,
  toSimpleFraction
} from "../src/calculator/mathEngine.js";
import { convertUnitValue } from "../src/calculator/unitConverter.js";
import {
  calculateDateDifference,
  addDateDuration,
  calculateBmi
} from "../src/calculator/utilityTools.js";

if (!globalThis.crypto) {
  globalThis.crypto = webcrypto;
}

test(".secura v2 encrypts, inspects, streams chunks, and decrypts metadata + payload", async () => {
  const payloadText = "Top Secret Zero-Knowledge Payload " + "A".repeat(40000); // spans multiple 16KB chunks
  const rawBytes = new TextEncoder().encode(payloadText);
  const blob = new Blob([rawBytes], { type: "text/markdown" });

  const { blob: container, metadata, chunkCount } = await encryptToSecuraV2(
    blob,
    "CorrectHorseBatteryStaple!99",
    { name: "diary.md", mime: "text/markdown", kind: "note", noteTitle: "Personal Diary" },
    { chunkSize: 16384, iterations: 15000 }
  );

  assert.equal(chunkCount, Math.ceil(rawBytes.byteLength / 16384));
  assert.equal(metadata.name, "diary.md");

  const inspected = inspectSecuraContainer(new Uint8Array(await container.arrayBuffer()));
  assert.equal(inspected.format, "SEC2");
  assert.equal(inspected.version, 2);
  assert.equal(inspected.iterations, 15000);
  assert.equal(inspected.chunkSize, 16384);

  const restored = await decryptSecuraContainer(container, "CorrectHorseBatteryStaple!99");
  assert.equal(restored.format, "SEC2");
  assert.equal(restored.metadata.name, "diary.md");
  assert.equal(restored.metadata.kind, "note");
  assert.equal(restored.metadata.noteTitle, "Personal Diary");
  const restoredText = await restored.blob.text();
  assert.equal(restoredText, payloadText);
});

test(".secura v2 rejects wrong password and detects byte tampering", async () => {
  const raw = new TextEncoder().encode("Sensitive PDF content");
  const { blob: container } = await encryptToSecuraV2(
    raw,
    "StrongPass#1",
    { name: "id.pdf", mime: "application/pdf", kind: "pdf" },
    { iterations: 12000 }
  );

  await assert.rejects(() => decryptSecuraContainer(container, "WrongPass"), /Access denied/);

  const tampered = new Uint8Array(await container.arrayBuffer());
  tampered[tampered.length - 5] ^= 0xff;
  await assert.rejects(() => decryptSecuraContainer(tampered, "StrongPass#1"), /Integrity error/);
});

test(".secura v2 handles zero-byte empty file cleanly", async () => {
  const { blob: container } = await encryptToSecuraV2(
    new Uint8Array(0),
    "EmptyPass!23",
    { name: "empty.txt", mime: "text/plain", kind: "text" },
    { iterations: 10000 }
  );
  const restored = await decryptSecuraContainer(container, "EmptyPass!23");
  assert.equal(restored.blob.size, 0);
  assert.equal(restored.metadata.name, "empty.txt");
});

test("legacy v1 .secura container decrypts transparently", async () => {
  const salt = webcrypto.getRandomValues(new Uint8Array(16));
  const iv = webcrypto.getRandomValues(new Uint8Array(12));
  const keyMat = await webcrypto.subtle.importKey("raw", new TextEncoder().encode("LegacyPass"), { name: "PBKDF2" }, false, ["deriveKey"]);
  const key = await webcrypto.subtle.deriveKey(
    { name: "PBKDF2", salt, iterations: 100000, hash: "SHA-256" },
    keyMat,
    { name: "AES-GCM", length: 256 },
    false,
    ["encrypt"]
  );
  const cipher = new Uint8Array(await webcrypto.subtle.encrypt({ name: "AES-GCM", iv }, key, new TextEncoder().encode("Hello v1")));
  const v1 = new Uint8Array(28 + cipher.byteLength);
  v1.set(salt, 0);
  v1.set(iv, 16);
  v1.set(cipher, 28);

  const info = inspectSecuraContainer(v1);
  assert.equal(info.format, "LEGACY_V1");

  const restored = await decryptSecuraContainer(v1, "LegacyPass", { fallbackName: "doc.txt.secura" });
  assert.equal(restored.format, "LEGACY_V1");
  assert.equal(await restored.blob.text(), "Hello v1");
  assert.equal(restored.metadata.name, "doc.txt");
});

test("salted PIN verifier & password entropy evaluation", async () => {
  const verifier = await createPinVerifier("7391");
  assert.equal(await verifyPinAgainstVerifier("7391", verifier), true);
  assert.equal(await verifyPinAgainstVerifier("7392", verifier), false);

  const weak = evaluatePasswordStrength("123456");
  const strong = evaluatePasswordStrength("K9#mV!qP2xL$8nW4zR");
  assert.equal(weak.tier, 1);
  assert.equal(strong.tier, 4);
  assert.ok(DEFAULT_V2_ITERATIONS >= 310000);
});

test("mathEngine evaluates trig, precedence, factorials, implicit mul, and formats numbers", () => {
  assert.equal(evaluateExpression("sin(30)", { angleMode: "DEG" }).value, 0.5);
  assert.equal(evaluateExpression("2+3*4^2").value, 50);
  assert.equal(evaluateExpression("5!").value, 120);
  assert.equal(evaluateExpression("2(3+4)").value, 14);
  assert.equal(evaluateExpression("sqrt(144)+log(1000)").value, 15);
  assert.equal(toSimpleFraction(0.75), "3/4");
  assert.equal(formatCalculatorNumber(1234567.89, { grouping: "indian" }), "12,34,567.89");
  assert.equal(formatCalculatorNumber(1234567.89, { grouping: "western" }), "1,234,567.89");
  assert.equal(evaluateExpression("1/0").ok, false);
});

test("unitConverter and utilityTools compute accurate conversions", () => {
  assert.equal(Math.round(convertUnitValue("temperature", "C", "F", 100)), 212);
  assert.equal(Math.round(convertUnitValue("fuel", "l100km", "kmpl", 5)), 20);
  assert.equal(convertUnitValue("data", "GiB", "MiB", 1), 1024);

  const diff = calculateDateDifference("2026-01-01", "2026-01-31");
  assert.equal(diff.totalDays, 30);
  const added = addDateDuration("2026-01-01", { days: 10 });
  assert.equal(added.iso, "2026-01-11");

  const bmi = calculateBmi({ system: "metric", heightCm: 180, weightKg: 72 });
  assert.equal(bmi.bmi, 22.2);
  assert.equal(bmi.category, "Normal Weight");
});

test("inferKind routes archives, structured docs, code, and media accurately", () => {
  assert.equal(inferKind("", "bundle.zip"), "archive");
  assert.equal(inferKind("", "report.docx"), "archive");
  assert.equal(inferKind("", "notes.md"), "markdown");
  assert.equal(inferKind("", "data.csv"), "csv");
  assert.equal(inferKind("", "config.json"), "json");
  assert.equal(inferKind("", "main.kt"), "code");
  assert.equal(inferKind("image/png", "pic.png"), "photo");
  assert.equal(inferKind("video/mp4", "clip.mp4"), "video");
});
