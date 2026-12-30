require('dotenv').config();
const { Pool, types } = require('pg');
types.setTypeParser(1082, v => v); // DATE tetap string YYYY-MM-DD
const pool = new Pool({ connectionString: process.env.DATABASE_URL, options: '-c timezone=Asia/Jakarta' });
const q = async (sql, params) => (await pool.query(sql, params)).rows;
const fail = (status, message) => { throw Object.assign(new Error(message), { status }); };
module.exports = { pool, q, fail };