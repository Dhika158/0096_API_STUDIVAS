-- Jalankan setelah schema.sql. Data lama tidak dihapus.
BEGIN;

DROP VIEW semester_summaries;

CREATE TABLE semester_summaries (
  id SERIAL PRIMARY KEY,
  semester_id INT NOT NULL UNIQUE REFERENCES semesters ON DELETE CASCADE,
  total_credits INT NOT NULL DEFAULT 0,
  quality_points DOUBLE PRECISION NOT NULL DEFAULT 0,
  semester_gpa DOUBLE PRECISION,
  calculated_at TIMESTAMPTZ NOT NULL DEFAULT now());

CREATE FUNCTION recalc_summary(sid INT) RETURNS void LANGUAGE sql AS $$
  INSERT INTO semester_summaries(semester_id, total_credits, quality_points, semester_gpa)
  SELECT s.id,
    COALESCE(SUM(c.credits) FILTER (WHERE g.id IS NOT NULL), 0),
    COALESCE(SUM(c.credits * g.grade_point), 0),
    ROUND(SUM(c.credits * g.grade_point) / NULLIF(SUM(c.credits) FILTER (WHERE g.id IS NOT NULL), 0), 2)
  FROM semesters s
  LEFT JOIN courses c ON c.semester_id = s.id
  LEFT JOIN grade_scales g ON g.id = c.grade_scale_id
  WHERE s.id = sid
  GROUP BY s.id
  ON CONFLICT (semester_id) DO UPDATE SET total_credits = EXCLUDED.total_credits,
    quality_points = EXCLUDED.quality_points, semester_gpa = EXCLUDED.semester_gpa, calculated_at = now();
$$;

CREATE FUNCTION on_course_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP <> 'INSERT' THEN PERFORM recalc_summary(OLD.semester_id); END IF;
  IF TG_OP <> 'DELETE' THEN PERFORM recalc_summary(NEW.semester_id); END IF;
  RETURN NULL;
END $$;
CREATE TRIGGER courses_summary AFTER INSERT OR UPDATE OR DELETE ON courses
  FOR EACH ROW EXECUTE FUNCTION on_course_change();

CREATE FUNCTION on_semester_insert() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  PERFORM recalc_summary(NEW.id);
  RETURN NULL;
END $$;
CREATE TRIGGER semesters_summary AFTER INSERT ON semesters
  FOR EACH ROW EXECUTE FUNCTION on_semester_insert();

-- Ganti label skala ikut mengganti nilai mata kuliah yang memakainya
CREATE FUNCTION on_label_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  UPDATE courses SET final_grade_label = NEW.grade_label
  WHERE grade_scale_id = NEW.id AND final_grade_label IS NOT NULL;
  RETURN NULL;
END $$;
CREATE TRIGGER grade_label_sync AFTER UPDATE OF grade_label ON grade_scales
  FOR EACH ROW WHEN (OLD.grade_label IS DISTINCT FROM NEW.grade_label)
  EXECUTE FUNCTION on_label_change();

-- Isi rekap untuk semester yang sudah ada
SELECT recalc_summary(id) FROM semesters;

COMMIT;
