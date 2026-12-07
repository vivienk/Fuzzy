const { database, ensureSchema, requireUser, readBody, send, validCardId, normalizeCard } = require("../_fuzzy");

module.exports = async function handler(req, res) {
  const id = String(req.query.id || "");
  if (!validCardId(id)) return send(res, 404, { error: "Card not found." });
  try {
    await ensureSchema();
    const sql = database();
    if (req.method === "GET") {
      const rows = await sql.query("SELECT id, theme, music_track AS \"musicTrack\", snapshot, created_at AS \"createdAt\" FROM fuzzy_cards WHERE id = $1", [id]);
      return rows.length ? send(res, 200, rows[0], "public, max-age=60") : send(res, 404, { error: "Card not found." });
    }
    if (req.method === "PUT") {
      const ownerId = await requireUser(req);
      const card = normalizeCard(await readBody(req));
      const rows = await sql.query("UPDATE fuzzy_cards SET theme = $1, music_track = $2, snapshot = $3::jsonb, updated_at = now() WHERE id = $4 AND owner_id = $5 RETURNING id", [card.theme, card.musicTrack, card.snapshot, id, ownerId]);
      return rows.length ? send(res, 200, { id, updated: true }) : send(res, 404, { error: "Card not found or you do not own it." });
    }
    res.setHeader("Allow", "GET, PUT"); return send(res, 405, { error: "Method not allowed." });
  } catch (error) {
    console.error("Card API error:", error.message);
    return send(res, error.status || 500, { error: error.status ? error.message : "Could not load this card." });
  }
};
module.exports.config = { api: { bodyParser: false } };
