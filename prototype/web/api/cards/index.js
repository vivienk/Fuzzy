const { database, ensureSchema, requireUser, readBody, send, cardId, normalizeCard } = require("../_fuzzy");

module.exports = async function handler(req, res) {
  try {
    if (req.method !== "POST") { res.setHeader("Allow", "POST"); return send(res, 405, { error: "Method not allowed." }); }
    const ownerId = await requireUser(req);
    const card = normalizeCard(await readBody(req));
    await ensureSchema();
    const id = cardId();
    await database().query("INSERT INTO fuzzy_cards (id, owner_id, theme, music_track, snapshot) VALUES ($1, $2, $3, $4, $5::jsonb)", [id, ownerId, card.theme, card.musicTrack, card.snapshot]);
    return send(res, 201, { id, shareUrl: `https://${req.headers.host}/card/${id}` });
  } catch (error) {
    console.error("Card creation error:", error.message);
    return send(res, error.status || 500, { error: error.status ? error.message : "Could not save this card." });
  }
};
module.exports.config = { api: { bodyParser: false } };
