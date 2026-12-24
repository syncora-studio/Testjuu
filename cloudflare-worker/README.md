# Syncora Cloudflare Worker (Free Tier)

This Worker runs on **Cloudflare Workers Free Plan** (100,000 requests/day) with zero exposed API keys.

## What it gives Syncora
- `GET /health` — Check Worker status and whether TURN is configured.
- `GET /meta?url=...` — Fetch video title, thumbnail, `og:video`, JSON-LD, and direct MP4/HLS/DASH URLs without browser CORS errors.
- `GET /probe?url=...` — Probe `Content-Type` and full file size (`Content-Range`) of any stream.
- `GET /turn` — Generate short-lived WebRTC TURN credentials (Cloudflare Calls or Metered.ca) from Worker Secrets.

## خطوات التجهيز (3 دقائق — مجاني تماماً)

1. **إنشاء حساب مجاني في Cloudflare**  
   افتح `dash.cloudflare.com` وسجّل حساباً مجانياً.

2. **نشر الـ Worker**  
   من مجلد `cloudflare-worker/` نفّذ:
   ```bash
   npx wrangler login
   npx wrangler deploy
   ```
   ستحصل على رابط مثل: `https://syncora-worker.<your-name>.workers.dev`

3. **إضافة سيرفر الصوت المجاني (TURN) — اختياري لكن مهم للمكالمات**
   - **خيار A (Cloudflare Calls TURN — مجاني):** أنشئ مفتاح TURN من Cloudflare Dashboard، ثم نفّذ:
     ```bash
     npx wrangler secret put CF_TURN_KEY_ID
     npx wrangler secret put CF_TURN_API_TOKEN
     ```
   - **خيار B (Metered.ca Open Relay — مجاني):** أنشئ حساباً في `metered.ca` واحصل على الـ Domain و الـ API Key، ثم نفّذ:
     ```bash
     npx wrangler secret put METERED_DOMAIN
     npx wrangler secret put METERED_API_KEY
     ```
   - أو أدخل بيانات TURN مباشرة داخل تطبيق Syncora: **الإعدادات ← الصوت ← إعدادات TURN**.

4. **تحديث النطاق المسموح (`ALLOWED_ORIGINS`)**  
   في `wrangler.toml` أضف رابط موقع Syncora الخاص بك (مفصولاً بفاصلة إذا كان أكثر من رابط) ثم أعد `npx wrangler deploy`.

## Run tests locally
```bash
node --test cloudflare-worker/worker.test.mjs
```
