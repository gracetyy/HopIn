import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.ts";
import { parseVerdict, verifyPhoto } from "../src/provider.ts";

test("reads a verdict from json, a leading word, or one clear word", () => {
  assert.equal(parseVerdict({ response: '{"verdict":"accepted"}' }).verdict, "accepted");
  assert.equal(parseVerdict({ response: '```json\n{"verdict":"rejected"}\n```' }).verdict, "rejected");
  assert.equal(parseVerdict({ response: 'Here is the response in the format you requested:\n\n{"verdict":"rejected"}' }).verdict, "rejected");
  assert.equal(parseVerdict({ response: { verdict: "Accepted" } }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "accepted" }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "Accept." }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "The study desk is in the photo, so accepted" }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "not accepted" }).verdict, "rejected");
  assert.equal(parseVerdict({ response: "accepted. The desk is in the room." }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "accepted\nStart with one English word: accepted or rejected." }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "Start with one English word: accepted or rejected.\naccepted" }).verdict, "accepted");
  assert.equal(parseVerdict({ response: 'accepted {"verdict":"rejected"}' }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "The photo is not a rejected one." }).verdict, "accepted");
  assert.equal(parseVerdict({ response: "This photo should not be accepted." }).verdict, "rejected");
  assert.equal(parseVerdict({ result: { response: "rejected" } }).verdict, "rejected");
  assert.equal(parseVerdict("accepted").verdict, "accepted");
  for (const response of ['{"verdict":"maybe"}', '{"verdict":true}', "accepted or rejected", '{"verdict":"accepted"} {"verdict":"rejected"}']) {
    assert.equal(parseVerdict({ response }).verdict, "unavailable");
  }
});

test("a clear reply uses one model call and enough tokens for a full sentence", async () => {
  let calls = 0;
  let tokens = 0;
  const ai = {
    run: async (_model, input) => {
      calls += 1;
      tokens = input.max_tokens;
      return { response: "accepted" };
    },
  };
  assert.equal((await verifyPhoto(ai, "Study", new Uint8Array([1]))).verdict, "accepted");
  assert.equal(calls, 1);
  assert.ok(tokens >= 64);
});

test("an unreadable reply gets one more attempt", async () => {
  const replies = ["The photo shows a chair.", "rejected"];
  let calls = 0;
  const ai = { run: async () => ({ response: replies[calls++] }) };
  assert.equal((await verifyPhoto(ai, "Study", new Uint8Array([1]))).verdict, "rejected");
  assert.equal(calls, 2);
});

test("provider failure is retryable", async () => {
  let calls = 0;
  const ai = { run: async () => { calls += 1; throw new Error("quota"); } };
  assert.equal((await verifyPhoto(ai, "Study", new Uint8Array([1]), 1000)).verdict, "unavailable");
  assert.equal(calls, 2);
});

test("a stalled model call falls through to the next attempt", async () => {
  let calls = 0;
  const ai = {
    run: async () => {
      calls += 1;
      if (calls === 1) return new Promise(() => {});
      return { response: "accepted" };
    },
  };
  const started = Date.now();
  assert.equal((await verifyPhoto(ai, "Study", new Uint8Array([1]), 40)).verdict, "accepted");
  assert.equal(calls, 2);
  assert.ok(Date.now() - started < 1000);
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
