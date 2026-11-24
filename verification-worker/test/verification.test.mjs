import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.ts";
import { parseVerdict, verifyPhoto } from "../src/provider.ts";

test("accepts structured verdicts and treats malformed output as unavailable", () => {
  assert.equal(parseVerdict({ response: '{"verdict":"accepted"}' }).verdict, "accepted");
  assert.equal(parseVerdict({ response: '```json\n{"verdict":"rejected"}\n```' }).verdict, "rejected");
  assert.equal(parseVerdict({ response: 'Here is the response in the format you requested:\n\n{"verdict":"rejected"}' }).verdict, "rejected");
  for (const response of ['accepted', '{"verdict":"maybe"}', '{"verdict":true}']) {
    assert.equal(parseVerdict({ response }).verdict, "unavailable");
  }
});

test("provider failure is retryable", async () => {
  const ai = { run: async () => { throw new Error("quota"); } };
  assert.equal((await verifyPhoto(ai, "Study", new Uint8Array([1]))).verdict, "unavailable");
});

test("key is checked before model invocation", async () => {
  let called = false;
  const env = { VERIFICATION_KEY: "private-test-key", AI: { run: async () => { called = true; } } };
  const response = await worker.fetch(new Request("https://example.test/verify", { method: "POST" }), env);
  assert.equal(response.status, 401);
  assert.equal(called, false);
});

test("valid multipart request returns verdict", async () => {
  const form = new FormData();
  form.set("goal", "Study");
  form.set("image", new File([new Uint8Array([255, 216, 255])], "capture.jpg", { type: "image/jpeg" }));
  const request = new Request("https://example.test/verify", {
    method: "POST", headers: { "X-Verification-Key": "private-test-key" }, body: form,
  });
  const response = await worker.fetch(request, {
    VERIFICATION_KEY: "private-test-key", AI: { run: async () => ({ response: '{"verdict":"accepted"}' }) },
  });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).verdict, "accepted");
});
