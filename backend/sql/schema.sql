CREATE TABLE users (
  id SERIAL PRIMARY KEY, full_name TEXT NOT NULL, email TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE refresh_tokens (
  token_hash TEXT PRIMARY KEY, user_id INT NOT NULL REFERENCES users ON DELETE CASCADE,
  expires_at TIMESTAMPTZ NOT NULL);
CREATE TABLE semesters (
  id SERIAL PRIMARY KEY, user_id INT NOT NULL REFERENCES users ON DELETE CASCADE,
  name TEXT NOT NULL, academic_year TEXT NOT NULL, start_date DATE, end_date DATE,
  is_active BOOLEAN NOT NULL DEFAULT false, CHECK (end_date >= start_date));
CREATE UNIQUE INDEX one_active_semester ON semesters(user_id) WHERE is_active;
CREATE TABLE grade_scales (
  id SERIAL PRIMARY KEY, user_id INT NOT NULL REFERENCES users ON DELETE CASCADE,
  grade_label TEXT NOT NULL, grade_point NUMERIC(4,2) NOT NULL CHECK (grade_point >= 0),
  score_min NUMERIC(5,2), score_max NUMERIC(5,2), is_active BOOLEAN NOT NULL DEFAULT true,
  CHECK ((score_min IS NULL) = (score_max IS NULL)), CHECK (score_max >= score_min));
CREATE UNIQUE INDEX unique_grade_label ON grade_scales(user_id, lower(grade_label));
CREATE TABLE courses (
  id SERIAL PRIMARY KEY, semester_id INT NOT NULL REFERENCES semesters ON DELETE CASCADE,
  grade_scale_id INT REFERENCES grade_scales ON DELETE SET NULL,
  course_code TEXT, course_name TEXT NOT NULL, credits INT NOT NULL CHECK (credits > 0),
  lecturer TEXT, final_grade_label TEXT, final_score NUMERIC(5,2));
CREATE TABLE schedules (
  id SERIAL PRIMARY KEY, course_id INT NOT NULL REFERENCES courses ON DELETE CASCADE,
  day INT NOT NULL CHECK (day BETWEEN 1 AND 7), start_time TIME NOT NULL, end_time TIME NOT NULL,
  room TEXT, CHECK (end_time > start_time));
CREATE TABLE tasks (
  id SERIAL PRIMARY KEY, course_id INT NOT NULL REFERENCES courses ON DELETE CASCADE,
  title TEXT NOT NULL, description TEXT,
  priority TEXT NOT NULL DEFAULT 'SEDANG' CHECK (priority IN ('RENDAH','SEDANG','TINGGI')),
  deadline TIMESTAMPTZ NOT NULL,
  status TEXT NOT NULL DEFAULT 'BELUM_SELESAI' CHECK (status IN ('BELUM_SELESAI','SELESAI')),
  completed_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE todo_items (
  id SERIAL PRIMARY KEY, user_id INT NOT NULL REFERENCES users ON DELETE CASCADE,
  course_id INT REFERENCES courses ON DELETE SET NULL,
  title TEXT NOT NULL, description TEXT, due_date DATE,
  priority TEXT NOT NULL DEFAULT 'SEDANG' CHECK (priority IN ('RENDAH','SEDANG','TINGGI')),
  status TEXT NOT NULL DEFAULT 'BELUM_SELESAI' CHECK (status IN ('BELUM_SELESAI','SELESAI')),
  completed_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE notes (
  id SERIAL PRIMARY KEY, course_id INT NOT NULL REFERENCES courses ON DELETE CASCADE,
  title TEXT NOT NULL, content TEXT NOT NULL, tags TEXT, updated_at TIMESTAMPTZ NOT NULL DEFAULT now());
-- Rekap dibuat sebagai VIEW agar selalu dihitung ulang (FR-38)
CREATE VIEW semester_summaries AS
SELECT s.id AS semester_id, s.user_id,
  COALESCE(SUM(c.credits) FILTER (WHERE g.id IS NOT NULL),0)::int AS total_credits,
  COALESCE(SUM(c.credits * g.grade_point),0)::float AS quality_points,
  ROUND(SUM(c.credits * g.grade_point) / NULLIF(SUM(c.credits) FILTER (WHERE g.id IS NOT NULL),0),2)::float AS semester_gpa
FROM semesters s LEFT JOIN courses c ON c.semester_id = s.id
LEFT JOIN grade_scales g ON g.id = c.grade_scale_id
GROUP BY s.id;