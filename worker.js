// Nova proxy: يمرّر فقط (1) آخر إصدار لمستودع GitHub و(2) ملفات إصدارات GitHub العامة.
// لا يعمل كبروكسي عام: طرق GET/HEAD فقط، نطاقات GitHub فقط، ومسارات الإصدارات فقط، ولا يتبع التحويل إلى خارج GitHub.
const GH_HOSTS = ["github.com", "githubusercontent.com"];
const okHost = (h) => GH_HOSTS.some((d) => h === d || h.endsWith("." + d));
const okPath = (host, path) =>
  host.endsWith("githubusercontent.com") || /\/releases\/(download\/[^/]+|latest\/download)\/[^/]+$/.test(path);
const REPO_RE = /^\/gh\/(repos\/[\w.-]{1,100}\/[\w.-]{1,100}\/releases\/latest)$/;
const MAX_REDIRECTS = 4;

const baseHeaders = {
  "x-content-type-options": "nosniff",
  "cache-control": "public, max-age=60",
  "access-control-allow-origin": "*", // التطبيق الأصلي لا يحتاجها؛ تُبقي قراءة JSON من الصفحات ممكنة فقط
};

const json = (body, status) =>
  new Response(body, { status, headers: { ...baseHeaders, "content-type": "application/json; charset=utf-8" } });

async function fetchFollow(url, init) {
  let u = new URL(url);
  for (let i = 0; i <= MAX_REDIRECTS; i++) {
    if (u.protocol !== "https:" || !okHost(u.hostname)) return new Response("forbidden redirect", { status: 403 });
    const r = await fetch(u.toString(), { ...init, redirect: "manual" });
    if (r.status >= 300 && r.status < 400 && r.headers.get("location")) {
      u = new URL(r.headers.get("location"), u);
      continue;
    }
    return r;
  }
  return new Response("too many redirects", { status: 508 });
}

export default {
  async fetch(req) {
    if (req.method !== "GET" && req.method !== "HEAD") return new Response("method not allowed", { status: 405 });
    const url = new URL(req.url);
    const m = url.pathname.match(REPO_RE);

    if (m) {
      const r = await fetch("https://api.github.com/" + m[1], {
        headers: { "User-Agent": "nova-go-proxy", Accept: "application/vnd.github+json" },
      });
      return json(r.body, r.status);
    }

    if (url.pathname === "/dl") {
      let target;
      try {
        target = new URL(url.searchParams.get("u") || "");
      } catch (e) {
        return new Response("bad url", { status: 400 });
      }
      if (target.protocol !== "https:" || !okHost(target.hostname) || !okPath(target.hostname, target.pathname))
        return new Response("forbidden", { status: 403 });
      const r = await fetchFollow(target.toString(), { headers: { "User-Agent": "nova-go-proxy" } });
      const h = new Headers({ "x-content-type-options": "nosniff" });
      for (const k of ["content-type", "content-length", "content-disposition"]) {
        if (r.headers.get(k)) h.set(k, r.headers.get(k));
      }
      return new Response(r.body, { status: r.status, headers: h });
    }

    return new Response("nova proxy ok", { status: 200, headers: { "x-content-type-options": "nosniff" } });
  },
};
