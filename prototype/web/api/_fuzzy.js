const { neon } = require("@neondatabase/serverless");
const { verifyToken } = require("@clerk/backend");

const MAX_SNAPSHOT_BYTES = 256 * 1024;
const THEMES = new Set(["north-pole", "wizard", "candyland"]);
let schemaReady;

function send(res, status, body, cache = "no-store") {
  res.status(status).setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", cache);
  return res.end(JSON.stringify(body));
}

function database() {
  if (!process.env.DATABASE_URL) throw Object.assign(new Error("Card database is not configured."), { status: 503 });
  return neon(process.env.DATABASE_URL);
}

async function ensureSchema() {
  if (!schemaReady) {
    const sql = database();
    schemaReady = (async () => {
      await sql`CREATE TABLE IF NOT EXISTS fuzzy_cards (
        id text PRIMARY KEY,
        owner_id text NOT NULL,
        theme text NOT NULL,
        music_track text,
        snapshot jsonb NOT NULL,
        created_at timestamptz NOT NULL DEFAULT now(),
        updated_at timestamptz NOT NULL DEFAULT now()
      )`;
      await sql`CREATE INDEX IF NOT EXISTS fuzzy_cards_owner_idx ON fuzzy_cards(owner_id, updated_at DESC)`;
    })().catch((error) => { schemaReady = undefined; throw error; });
  }
  return schemaReady;
}

async function requireUser(req) {
  const header = String(req.headers.authorization || "");
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  if (!token) throw Object.assign(new Error("Sign in is required to create or edit a card."), { status: 401 });
  try {
    const claims = await verifyToken(token, { secretKey: process.env.CLERK_SECRET_KEY });
    if (!claims.sub) throw new Error("Token has no user.");
    return claims.sub;
  } catch {
    throw Object.assign(new Error("Your sign-in session is invalid or has expired."), { status: 401 });
  }
}

function readBody(req) {
  if (req.body && typeof req.body === "object") return Promise.resolve(req.body);
  return new Promise((resolve, reject) => {
    const chunks = []; let length = 0;
    req.on("data", (chunk) => {
      length += chunk.length;
      if (length > MAX_SNAPSHOT_BYTES) reject(Object.assign(new Error("Card snapshot is too large."), { status: 413 }));
      else chunks.push(chunk);
    });
    req.on("end", () => { try { resolve(JSON.parse(Buffer.concat(chunks).toString("utf8"))); } catch { reject(Object.assign(new Error("Invalid JSON."), { status: 400 })); } });
    req.on("error", reject);
  });
}

function cardId() { return `fzy_${crypto.randomUUID().replaceAll("-", "")}`; }
function validCardId(value) { return /^fzy_[a-f0-9]{32}$/.test(String(value)); }
function normalizeCard(body) {
  const theme = String(body.theme || "");
  if (!THEMES.has(theme)) throw Object.assign(new Error("Choose North Pole, Wizard, or Candyland."), { status: 400 });
  if (!body.snapshot || typeof body.snapshot !== "object" || Array.isArray(body.snapshot)) throw Object.assign(new Error("A card snapshot is required."), { status: 400 });
  const snapshot = JSON.stringify(body.snapshot);
  if (Buffer.byteLength(snapshot) > MAX_SNAPSHOT_BYTES) throw Object.assign(new Error("Card snapshot is too large."), { status: 413 });
  const musicTrack = body.musicTrack == null ? null : String(body.musicTrack).slice(0, 120);
  return { theme, snapshot, musicTrack };
}

module.exports = { database, ensureSchema, requireUser, readBody, send, cardId, validCardId, normalizeCard };
