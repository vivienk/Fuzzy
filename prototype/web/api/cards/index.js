const { database, ensureSchema, requireUser, readBody, send, cardId, normalizeCard } = require("../_fuzzy");

// Temporary no-account sharing is intentionally narrow: immutable public cards only, with a
// small per-IP creation limit. Once Android Clerk is connected, authenticated owners can use
// the existing edit path without changing any public link.
const anonymousRuns = new Map();
function allowAnonymous(req) {
  const ip = String(req.headers["x-forwarded-for"] || "unknown").split(",")[0].trim();
  const now = Date.now(), prior = anonymousRuns.get(ip) || { startedAt: now, count: 0 };
  if (now - prior.startedAt > 60 * 60 * 1000) { prior.startedAt = now; prior.count = 0; }
  if (prior.count >= 12) throw Object.assign(new Error("Too many share links created. Please try again in an hour."), { status: 429 });
  prior.count += 1; anonymousRuns.set(ip, prior);
}

module.exports = async function handler(req, res) {
  try {
    if (req.method !== "POST") { res.setHeader("Allow", "POST"); return send(res, 405, { error: "Method not allowed." }); }
    const card = normalizeCard(await readBody(req));
    await ensureSchema();
    const id = cardId();
    let ownerId;
    try { ownerId = await requireUser(req); }
    catch (error) {
      if (error.status !== 401) throw error;
      allowAnonymous(req);
      ownerId = `anonymous:${id}`;
    }
    await database().query("INSERT INTO fuzzy_cards (id, owner_id, theme, music_track, snapshot) VALUES ($1, $2, $3, $4, $5::jsonb)", [id, ownerId, card.theme, card.musicTrack, card.snapshot]);
    return send(res, 201, { id, shareUrl: `https://${req.headers.host}/card/${id}` });
  } catch (error) {
    console.error("Card creation error:", error.message);
    return send(res, error.status || 500, { error: error.status ? error.message : "Could not save this card." });
  }
};
module.exports.config = { api: { bodyParser: false } };
