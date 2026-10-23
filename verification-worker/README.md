# Photo verification worker

Private course-demo endpoint: `POST /verify` with header `X-Verification-Key` and multipart fields `goal` (title) and `image` (JPEG/PNG). Returns `{ "verdict": "accepted|rejected|unavailable", "reason": "..." }`. Unavailable returns HTTP 503 and supports retry. Invalid input returns 400; a missing/wrong key returns 401. `provider.ts` owns the model call and response parsing.

Run `npm install`, `npm run check`, and `npm test`. Deployment inputs are a Cloudflare account on **Workers Free**, an AI binding, and a secret named `VERIFICATION_KEY`. Set the matching demo endpoint/key in the Android developer's untracked local configuration. A distributed app can reveal this key; public release authentication belongs to the Supabase integration. The worker assesses visual consistency; the completion service owns time, location and rewards.

The selected model is `@cf/meta/llama-3.2-11b-vision-instruct`. Before first use, the account owner must review Meta's license/AUP and send the documented `{"prompt":"agree"}` request. This repository prepares the worker for review; deployment and model calls are setup actions.

Cloudflare documents 10,000 free neurons per day, resetting at 00:00 UTC. Workers Free stops further operations at the allocation; Workers Paid bills excess use. Request cost varies with tokens/image processing, so there is no fixed free photo count. Keep the account on Free for the intended demo budget.

Sources: [vision model and setup](https://developers.cloudflare.com/workers-ai/models/llama-3.2-11b-vision-instruct/), [Workers AI pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/).
