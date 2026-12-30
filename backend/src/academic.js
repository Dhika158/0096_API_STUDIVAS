const router = require('express').Router();
const { q, fail } = require('./db');

async function progress(uid) {
  const rows = await q(`SELECT v.*, s.name, s.academic_year FROM semester_summaries v
    JOIN semesters s ON s.id=v.semester_id WHERE v.user_id=$1 ORDER BY s.start_date NULLS LAST, s.id`, [uid]);
  let credits = 0, points = 0;
  const semesters = rows.map(r => {
    credits += r.total_credits; points += r.quality_points;
    return { ...r, cumulative_gpa: credits ? +(points / credits).toFixed(2) : null };
  });
  return { semesters, total_credits: credits, gpa: semesters.at(-1)?.cumulative_gpa ?? null };
}

async function productivity(uid, from, to) {
  const [r] = await q(`
    WITH items AS (
      SELECT t.status, t.completed_at::date AS done, t.deadline::date AS target,
        t.completed_at<=t.deadline AS ontime, t.created_at::date AS made
      FROM tasks t JOIN courses c ON c.id=t.course_id JOIN semesters s ON s.id=c.semester_id WHERE s.user_id=$1
      UNION ALL
      SELECT status, completed_at::date, due_date, completed_at::date<=due_date, created_at::date
      FROM todo_items WHERE user_id=$1),
    p AS (SELECT COALESCE($2::date, current_date-29) AS f, COALESCE($3::date, current_date) AS t),
    x AS (SELECT * FROM items, p WHERE COALESCE(target, made) BETWEEN f AND t)
    SELECT f AS "from", t AS "to", t-f+1 AS days,
      (SELECT count(*) FROM x)::int AS total,
      (SELECT count(*) FROM x WHERE status='SELESAI')::int AS done,
      (SELECT count(*) FROM x WHERE status='SELESAI' AND target IS NOT NULL)::int AS done_with_target,
      (SELECT count(*) FROM x WHERE status='SELESAI' AND ontime)::int AS ontime,
      (SELECT count(DISTINCT done) FROM items WHERE done BETWEEN f AND t)::int AS active_days
    FROM p`, [uid, from || null, to || null]);
  if (r.days < 1) fail(400, 'Periode tidak valid');
  const pct = (a, b) => b ? Math.round(a / b * 1000) / 10 : null;
  const result = { from: r.from, to: r.to, completion: pct(r.done, r.total),
    ontime: pct(r.ontime, r.done_with_target), consistency: pct(r.active_days, r.days) };
  const values = [result.completion, result.ontime, result.consistency].filter(v => v !== null);
  const score = r.total ? Math.round(values.reduce((a, b) => a + b, 0) / values.length * 10) / 10 : null;
  const category = score === null ? 'Data belum cukup' : score >= 80 ? 'Rajin/Konsisten' : score >= 50 ? 'Cukup Konsisten' : 'Perlu Ditingkatkan';
  return { ...result, score, category, note: 'Dihitung hanya dari tugas dan To Do List yang Anda catat.' };
}

const schedules = (uid, todayOnly) => q(`SELECT j.*, c.course_name FROM schedules j JOIN courses c ON c.id=j.course_id
  JOIN semesters s ON s.id=c.semester_id WHERE s.user_id=$1
  ${todayOnly ? 'AND s.is_active AND j.day=extract(isodow FROM current_date)' : ''} ORDER BY j.day, j.start_time`, [uid]);
const openTasks = uid => q(`SELECT t.*, c.course_name FROM tasks t JOIN courses c ON c.id=t.course_id
  JOIN semesters s ON s.id=c.semester_id WHERE s.user_id=$1 AND t.status='BELUM_SELESAI' ORDER BY t.deadline`, [uid]);
const openTodos = uid => q(`SELECT * FROM todo_items WHERE user_id=$1 AND status='BELUM_SELESAI' ORDER BY due_date`, [uid]);

router.get('/profile', async (req, res) =>
  res.json((await q('SELECT id,full_name,email,created_at FROM users WHERE id=$1', [req.userId]))[0]));
router.get('/progress', async (req, res) => res.json(await progress(req.userId)));
router.get('/statistics', async (req, res) => res.json(await productivity(req.userId, req.query.from, req.query.to)));

router.get('/dashboard', async (req, res) => {
  const uid = req.userId;
  const [semester] = await q(`SELECT s.*, count(c.id)::int AS course_count, COALESCE(sum(c.credits),0)::int AS credits
    FROM semesters s LEFT JOIN courses c ON c.semester_id=s.id WHERE s.user_id=$1 AND s.is_active GROUP BY s.id`, [uid]);
  const [tasks, todos, today, academic, stats] = await Promise.all(
    [openTasks(uid), openTodos(uid), schedules(uid, true), progress(uid), productivity(uid)]);
  res.json({ active_semester: semester || null, today_schedules: today,
    open_tasks: tasks.length, nearest_task: tasks[0] || null, open_todos: todos.length,
    semester_gpa: academic.semesters.find(s => s.semester_id === semester?.id)?.semester_gpa ?? null,
    gpa: academic.gpa, productivity: stats });
});

const reports = { schedules, tasks: openTasks, todos: openTodos, progress, productivity: uid => productivity(uid) };
router.get('/reports/:type', async (req, res) => {
  if (!Object.hasOwn(reports, req.params.type)) fail(404, 'Jenis laporan tidak dikenal');
  res.json({ type: req.params.type, generated_at: new Date(), data: await reports[req.params.type](req.userId) });
});
module.exports = router;
