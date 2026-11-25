import { verifyPhoto, unavailable } from "./provider.ts";
import type { VisionBinding } from "./provider.ts";

export interface Env { AI: VisionBinding; VERIFICATION_KEY: string }

const json = (body: unknown, status = 200) => Response.json(body, {
  status, headers: { "Cache-Control": "no-store" },
});

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (new URL(request.url).pathname !== "/verify") return json({ error: "not_found" }, 404);
    if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);
    if (!env.VERIFICATION_KEY) return json(unavailable(), 503);
    if (request.headers.get("X-Verification-Key") !== env.VERIFICATION_KEY) {
      return json({ error: "unauthorized" }, 401);
    }
    let form: FormData;
    try { form = await request.formData(); }
    catch { return json({ error: "invalid_multipart" }, 400); }
    const goal = form.get("goal");
    const image = form.get("image");
    if (typeof goal !== "string" || !goal.trim() || !(image instanceof File) || !image.size) {
      return json({ error: "goal_and_jpeg_or_png_required" }, 400);
    }
    const bytes = new Uint8Array(await image.arrayBuffer());
    const type = image.type.toLowerCase();
    const jpeg = bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
    const png = bytes.length >= 8 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47;
    if (!["image/jpeg", "image/jpg", "image/png"].includes(type) && !jpeg && !png) {
      return json({ error: "goal_and_jpeg_or_png_required" }, 400);
    }
    const result = await verifyPhoto(env.AI, goal.trim(), bytes);
    return json(result, result.verdict === "unavailable" ? 503 : 200);
  },
};
