const { Router } = require('express');
const { pool, q, fail } = require('./db');

const myCourses = n => `SELECT c.id FROM courses c JOIN semesters s ON s.id=c.semester_id WHERE s.user_id=$${n}`;
const viaCourse = n => `t.course_id IN (${myCourses(n)})`;
const byUser = n => `t.user_id=$${n}`;
const courseName = '(SELECT course_name FROM courses WHERE id=t.course_id)';

const ownCourse = async (db, d, uid) => {
  const r = await db.query(`${myCourses(1)} AND c.id=$2`, [uid, d.course_id]);
  if (!r.rowCount) fail(404, 'Mata kuliah tidak ditemukan');
};
const completion = d => { d.completed_at = d.status === 'SELESAI' ? d.completed_at || new Date() : null; };

// Petakan ulang bobot semua mata kuliah milik user (label diutamakan, lalu rentang angka)
const remap = (db, uid) => db.query(`
  UPDATE courses c SET grade_scale_id = (
    SELECT g.id FROM grade_scales g WHERE g.user_id=$1 AND g.is_active AND
      CASE WHEN c.final_grade_label IS NOT NULL THEN lower(g.grade_label)=lower(c.final_grade_label)
           ELSE c.final_score BETWEEN g.score_min AND g.score_max END
    LIMIT 1)
  WHERE c.id IN (${myCourses(1)})`, [uid]);

const resources = {
  semesters: {
    table: 'semesters', owner: byUser, userColumn: true,
    fields: ['name', 'academic_year', 'start_date', 'end_date', 'is_active'],
    search: ['name', 'academic_year'], filters: ['is_active'],
    before: async (db, d, uid) => {
      if (String(d.is_active) === 'true') await db.query('UPDATE semesters SET is_active=false WHERE user_id=$1', [uid]);
    }
  },
  'grade-scales': {
    table: 'grade_scales', owner: byUser, userColumn: true,
    fields: ['grade_label', 'grade_point', 'score_min', 'score_max', 'is_active'],
    search: ['grade_label'], filters: ['is_active'], after: remap,
    before: async (db, d, uid, id) => {
      if (d.score_min == null || d.score_max == null) return;
      const r = await db.query(`SELECT 1 FROM grade_scales WHERE user_id=$1 AND id<>$2 AND is_active
        AND score_min<=$4 AND score_max>=$3`, [uid, id || 0, d.score_min, d.score_max]);
      if (r.rowCount) fail(409, 'Rentang nilai tumpang tindih');
    }
  },
  courses: {
    table: 'courses', owner: n => `t.semester_id IN (SELECT id FROM semesters WHERE user_id=$${n})`,
    fields: ['semester_id', 'course_code', 'course_name', 'credits', 'lecturer', 'final_grade_label', 'final_score'],
    search: ['course_code', 'course_name', 'lecturer'], filters: ['semester_id'], after: remap,
    before: async (db, d, uid) => {
      const r = await db.query('SELECT 1 FROM semesters WHERE id=$1 AND user_id=$2', [d.semester_id, uid]);
      if (!r.rowCount) fail(404, 'Semester tidak ditemukan');
      d.final_grade_label ||= null;
      if (d.final_grade_label) {
        const g = await db.query('SELECT 1 FROM grade_scales WHERE user_id=$1 AND is_active AND lower(grade_label)=lower($2)', [uid, d.final_grade_label]);
        if (!g.rowCount) fail(400, 'Label nilai belum ada di skala nilai');
      } else if (d.final_score != null) {
        const g = await db.query('SELECT 1 FROM grade_scales WHERE user_id=$1 AND is_active AND $2 BETWEEN score_min AND score_max', [uid, d.final_score]);
        if (!g.rowCount) fail(400, 'Nilai angka tidak masuk rentang skala mana pun');
      }
    }
  },
  schedules: {
    table: 'schedules', owner: viaCourse,
    fields: ['course_id', 'day', 'start_time', 'end_time', 'room'],
    search: ['room', courseName], filters: ['day', 'course_id'],
    before: async (db, d, uid, id) => {
      await ownCourse(db, d, uid);
      const r = await db.query(`SELECT 1 FROM schedules t WHERE ${viaCourse(1)} AND id<>$2 AND day=$3
        AND start_time<$5 AND end_time>$4`, [uid, id || 0, d.day, d.start_time, d.end_time]);
      if (r.rowCount) fail(409, 'Jadwal bentrok');
    }
  },
  tasks: {
    table: 'tasks', owner: viaCourse,
    fields: ['course_id', 'title', 'description', 'priority', 'deadline', 'status', 'completed_at'],
    search: ['title', courseName], filters: ['status', 'priority', 'course_id'],
    extra: `, CASE WHEN t.status='SELESAI' THEN NULL WHEN t.deadline<now() THEN 'Terlambat'
      WHEN t.deadline::date=current_date THEN 'Hari Ini' ELSE 'H-' || (t.deadline::date-current_date) END AS deadline_label`,
    before: async (db, d, uid) => { await ownCourse(db, d, uid); completion(d); }
  },
  todos: {
    table: 'todo_items', owner: byUser, userColumn: true,
    fields: ['course_id', 'title', 'description', 'due_date', 'priority', 'status', 'completed_at'],
    search: ['title'], filters: ['status', 'priority', 'due_date', 'course_id'],
    before: async (db, d, uid) => { if (d.course_id != null) await ownCourse(db, d, uid); completion(d); }
  },
  notes: {
    table: 'notes', owner: viaCourse,
    fields: ['course_id', 'title', 'content', 'tags', 'updated_at'],
    search: ['title', 'content'], filters: ['course_id'],
    before: async (db, d, uid) => { await ownCourse(db, d, uid); d.updated_at = new Date(); }
  }
};

function crud(cfg) {
  const router = Router();
  const select = `SELECT t.*${cfg.extra || ''} FROM ${cfg.table} t`;
  const find = async (db, id, uid) => {
    const r = await db.query(`${select} WHERE t.id=$1 AND ${cfg.owner(2)}`, [id, uid]);
    if (!r.rowCount) fail(404, 'Data tidak ditemukan');
    return r.rows[0];
  };
  // Transaksi + kunci baris user, supaya cek bentrok tidak balapan
  const tx = async (uid, work) => {
    const db = await pool.connect();
    try {
      await db.query('BEGIN');
      await db.query('SELECT 1 FROM users WHERE id=$1 FOR UPDATE', [uid]);
      const result = await work(db);
      await db.query('COMMIT');
      return result;
    } catch (e) { await db.query('ROLLBACK'); throw e; }
    finally { db.release(); }
  };
  const save = (req, id) => tx(req.userId, async db => {
    const data = id ? await find(db, id, req.userId) : {};
    for (const f of cfg.fields) if (req.body?.[f] !== undefined && f !== 'completed_at') data[f] = req.body[f];
    await cfg.before?.(db, data, req.userId, id);
    const cols = cfg.fields.filter(f => data[f] !== undefined);
    if (!id && cfg.userColumn) { cols.push('user_id'); data.user_id = req.userId; }
    const values = cols.map(c => data[c]);
    const sql = id
      ? `UPDATE ${cfg.table} SET ${cols.map((c, i) => `${c}=$${i + 1}`)} WHERE id=$${cols.length + 1} RETURNING id`
      : `INSERT INTO ${cfg.table}(${cols}) VALUES(${cols.map((_, i) => `$${i + 1}`)}) RETURNING id`;
    const { rows } = await db.query(sql, id ? [...values, id] : values);
    await cfg.after?.(db, req.userId);
    return find(db, rows[0].id, req.userId);
  });

  router.get('/', async (req, res) => {
    const params = [req.userId], where = [cfg.owner(1)];
    for (const f of cfg.filters) if (req.query[f] !== undefined) { params.push(req.query[f]); where.push(`t.${f}=$${params.length}`); }
    if (req.query.q) {
      params.push(`%${req.query.q}%`);
      where.push(`(${cfg.search.map(c => `${c} ILIKE $${params.length}`).join(' OR ')})`);
    }
    res.json(await q(`${select} WHERE ${where.join(' AND ')} ORDER BY t.id DESC`, params));
  });
  router.get('/:id', async (req, res) => res.json(await find(pool, req.params.id, req.userId)));
  router.post('/', async (req, res) => res.status(201).json(await save(req)));
  router.put('/:id', async (req, res) => res.json(await save(req, req.params.id)));
  router.delete('/:id', async (req, res) => {
    await tx(req.userId, async db => {
      await find(db, req.params.id, req.userId);
      await db.query(`DELETE FROM ${cfg.table} WHERE id=$1`, [req.params.id]);
      await cfg.after?.(db, req.userId);
    });
    res.json({ message: 'Data dihapus' });
  });
  return router;
}
module.exports = { resources, crud };
