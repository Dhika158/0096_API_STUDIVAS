const router = require('express').Router();
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const crypto = require('crypto');
const { q, fail } = require('./db');
const hash = t => crypto.createHash('sha256').update(t).digest('hex');
const access = id => jwt.sign({ id }, process.env.JWT_ACCESS_SECRET, { expiresIn: '15m' });

router.post('/register', async (req, res) => {
  const { full_name, email, password, confirm_password } = req.body || {};
  if (!full_name?.trim()) fail(400, 'Nama lengkap wajib diisi');
  if (!/^\S+@\S+\.\S+$/.test(email || '')) fail(400, 'Format email tidak valid');
  if (typeof password !== 'string' || password.length < 8) fail(400, 'Kata sandi minimal 8 karakter');
  if (password !== confirm_password) fail(400, 'Konfirmasi kata sandi tidak sama');
  const [user] = await q('INSERT INTO users(full_name,email,password_hash) VALUES($1,$2,$3) RETURNING id,full_name,email',
    [full_name.trim(), email.toLowerCase(), await bcrypt.hash(password, 10)]);
  res.status(201).json(user);
});

router.post('/login', async (req, res) => {
  const { email, password } = req.body || {};
  const [u] = await q('SELECT * FROM users WHERE email=$1', [String(email || '').toLowerCase()]);
  if (!u || !(await bcrypt.compare(String(password || ''), u.password_hash))) fail(401, 'Email atau kata sandi salah');
  const refresh = jwt.sign({ id: u.id, jti: crypto.randomUUID() }, process.env.JWT_REFRESH_SECRET, { expiresIn: '30d' });
  await q(`INSERT INTO refresh_tokens VALUES($1,$2,now()+interval '30 days')`, [hash(refresh), u.id]);
  res.json({ access_token: access(u.id), refresh_token: refresh });
});

router.post('/refresh', async (req, res) => {
  const token = String(req.body?.refresh_token || '');
  const [row] = await q('SELECT user_id FROM refresh_tokens WHERE token_hash=$1 AND expires_at>now()', [hash(token)]);
  if (!row) fail(401, 'Sesi berakhir, silakan login lagi');
  res.json({ access_token: access(row.user_id) });
});

router.post('/logout', async (req, res) => {
  await q('DELETE FROM refresh_tokens WHERE token_hash=$1', [hash(String(req.body?.refresh_token || ''))]);
  res.json({ message: 'Logout berhasil' });
});

function requireAuth(req, res, next) {
  try {
    req.userId = jwt.verify((req.headers.authorization || '').replace('Bearer ', ''), process.env.JWT_ACCESS_SECRET).id;
  } catch { return res.status(401).json({ message: 'Token tidak valid atau kedaluwarsa' }); }
  next();
}
module.exports = { router, requireAuth };
