const { fail } = require('./db');

for (const key of ['DATABASE_URL', 'JWT_ACCESS_SECRET', 'JWT_REFRESH_SECRET']) {
  if (!process.env[key]) throw new Error(`${key} belum diisi di .env`);
  if (process.env[key].startsWith('ganti_')) console.warn(`Peringatan: ${key} masih nilai contoh`);
}

const headers = (req, res, next) => {
  res.set({ 'X-Content-Type-Options': 'nosniff', 'X-Frame-Options': 'DENY', 'Cache-Control': 'no-store' });
  next();
};

// Maksimal 20 percobaan login/registrasi per 15 menit per IP
const hits = new Map();
const limitAuth = (req, res, next) => {
  const now = Date.now();
  let h = hits.get(req.ip);
  if (!h || now > h.reset) hits.set(req.ip, h = { count: 0, reset: now + 15 * 60 * 1000 });
  if (++h.count > 20) return res.status(429).json({ message: 'Terlalu banyak percobaan, coba lagi nanti' });
  next();
};

// Tolak objek/array dan teks yang terlalu panjang
const cleanBody = (req, res, next) => {
  for (const [key, value] of Object.entries(req.body || {})) {
    if (value !== null && typeof value === 'object') fail(400, `Format ${key} tidak valid`);
    if (typeof value === 'string' && value.length > 5000) fail(400, `${key} terlalu panjang`);
  }
  next();
};

module.exports = { headers, limitAuth, cleanBody };
