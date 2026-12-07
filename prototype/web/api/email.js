const { database, ensureSchema, readBody, send, validCardId } = require("./_fuzzy");

// Emails a saved card's link to one recipient. Mail is sent through Resend
// (RESEND_API_KEY, optional FUZZY_EMAIL_FROM). Only cards that already exist can be
// emailed, and sends are limited per sender IP and per card.
const EMAIL = /^[^\s@<>()",;:]+@[^\s@<>()",;:]+\.[^\s@<>()",;:]{2,}$/;
const perIp = new Map(), perCard = new Map();
const HOUR = 60 * 60 * 1000;

function limit(map, key, max, message) {
  const now = Date.now(), prior = map.get(key) || { startedAt: now, count: 0 };
  if (now - prior.startedAt > HOUR) { prior.startedAt = now; prior.count = 0; }
  if (prior.count >= max) throw Object.assign(new Error(message), { status: 429 });
  prior.count += 1; map.set(key, prior);
}

const escape = (value) => String(value).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const name = (value, fallback) => String(value || "").replace(/\s+/g, " ").trim().slice(0, 40) || fallback;

function compose(card, link) {
  const snapshot = card.snapshot || {};
  const to = name(snapshot.to, "you"), from = name(snapshot.from, "Santa");
  const note = String(snapshot.note || "").slice(0, 500);
  const subject = `${from === "Santa" ? "Someone" : from} sent you a Fuzzy Christmas card`;
  const text = `To: ${to}\nFrom: ${from}\n\nDear ${to},\n\n${note}\n\nWith Christmas warmth,\n${from}\n\nOpen your card: ${link}\n`;
  const html = `<!doctype html><html><body style="margin:0;background:#f8f2e9;font-family:Georgia,serif;color:#49362f">
<div style="max-width:560px;margin:32px auto;padding:32px;background:#fffcf2;border:2px solid #e8d7bb;border-radius:24px">
<p style="margin:0 0 18px;font:700 14px system-ui,sans-serif;color:#a84e42">To: ${escape(to)} &nbsp;·&nbsp; From: ${escape(from)}</p>
<p style="font-size:24px;margin:0 0 14px">Dear ${escape(to)},</p>
<p style="font-size:19px;line-height:1.6;white-space:pre-wrap;margin:0 0 18px">${escape(note)}</p>
<p style="font-size:18px;line-height:1.5;margin:0 0 26px">With Christmas warmth,<br>${escape(from)}</p>
<a href="${escape(link)}" style="display:inline-block;padding:13px 22px;border-radius:30px;background:#a84e42;color:#fff;text-decoration:none;font:700 16px system-ui,sans-serif">Open your card</a>
</div></body></html>`;
  return { subject, text, html };
}

module.exports = async function handler(req, res) {
  try {
    if (req.method !== "POST") { res.setHeader("Allow", "POST"); return send(res, 405, { error: "Method not allowed." }); }
    const body = await readBody(req);
    const cardId = String(body.cardId || ""), email = String(body.email || "").trim().slice(0, 254);
    if (!validCardId(cardId)) return send(res, 400, { error: "Wrap your card before emailing it." });
    if (!EMAIL.test(email)) return send(res, 400, { error: "Enter a valid email address." });
    if (!process.env.RESEND_API_KEY) return send(res, 503, { error: "Email delivery isn't set up yet. Copy the link instead." });
    limit(perIp, String(req.headers["x-forwarded-for"] || "unknown").split(",")[0].trim(), 10, "Too many emails sent. Please try again in an hour.");
    limit(perCard, cardId, 5, "This card has been emailed the maximum number of times.");
    await ensureSchema();
    const rows = await database().query("SELECT id, snapshot FROM fuzzy_cards WHERE id = $1", [cardId]);
    if (!rows.length) return send(res, 404, { error: "Card not found." });
    const message = compose(rows[0], `https://${req.headers.host}/card/${cardId}`);
    const response = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: { Authorization: `Bearer ${process.env.RESEND_API_KEY}`, "Content-Type": "application/json" },
      body: JSON.stringify({ from: process.env.FUZZY_EMAIL_FROM || "Fuzzy <onboarding@resend.dev>", to: [email], ...message }),
    });
    if (!response.ok) {
      console.error("Email provider error:", response.status, (await response.text()).slice(0, 300));
      return send(res, 502, { error: "The email couldn't be sent. Please try again or copy the link." });
    }
    return send(res, 200, { sent: true });
  } catch (error) {
    console.error("Email error:", error.message);
    return send(res, error.status || 500, { error: error.status ? error.message : "The email couldn't be sent." });
  }
};
module.exports.config = { api: { bodyParser: false } };
