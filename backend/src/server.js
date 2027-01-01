require('dotenv').config();
const express = require('express');
const auth = require('./auth');
const { resources, crud } = require('./resources');
const security = require('./security');

const app = express();
app.disable('x-powered-by');
app.use(security.headers);
app.use(express.json());
app.use(security.cleanBody);
app.use(['/api/auth/login', '/api/auth/register'], security.limitAuth);
app.get('/', (req, res) => res.json({ app: 'STUDIVA API', status: 'ok' }));
app.use('/api/auth', auth.router);
app.use('/api', auth.requireAuth);
for (const [name, cfg] of Object.entries(resources)) app.use(`/api/${name}`, crud(cfg));
app.use('/api', require('./academic'));
app.use((req, res) => res.status(404).json({ message: 'Endpoint tidak ditemukan' }));
app.use((err, req, res, next) => {
  const pg = { 23505: [409, 'Data sudah ada'], 23502: [400, 'Ada kolom wajib yang kosong'],
    23514: [400, 'Nilai input tidak valid'], 23503: [400, 'Data terkait tidak ditemukan'],
    '22P02': [400, 'Format input tidak valid'], '22007': [400, 'Format tanggal/waktu tidak valid'],
    '22008': [400, 'Tanggal/waktu di luar batas'], '22003': [400, 'Angka di luar batas'] }[err.code];
  const [status, message] = pg || [err.status || 500, err.status ? err.message : 'Terjadi kesalahan server'];
  if (status === 500) console.error(err);
  res.status(status).json({ message });
});
app.listen(process.env.PORT || 3000, () => console.log('STUDIVA API berjalan'));
