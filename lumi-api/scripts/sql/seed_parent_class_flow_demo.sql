-- PostgreSQL demo seed for the parent -> student -> instructor classroom flow.
-- Run manually against a disposable development database after Liquibase migrations.
-- The three named accounts (and 19 filler students) use the JHipster demo password: user.
-- Existing accounts with these logins are reset to that password and activated.
-- Parent and instructor are connected through the student's class, not a direct link.
-- Rerunnable: demo rows are found by login, join code, and marked titles.

BEGIN;

DO $$
DECLARE
    v_password_hash constant text := '$2a$10$VEjxo0jq2YG9Rbk2HmX9S.k1uZBGYUHdUcid3g/vfiEl7lwWgOH/K';
    v_class_code constant text := 'D20LUMI';
    v_parent_id bigint;
    v_instructor_id bigint;
    v_student_id bigint;
    v_class_id bigint;
    v_assignment_id bigint;
    v_exam_id bigint;
    v_bank_id bigint;
    v_question_id bigint;
    v_other_id bigint;
    v_login text;
    v_role text;
    v_first_name text;
    v_student_login text;
    i integer;
BEGIN
    -- These roles are part of the application's initial Liquibase data.
    IF EXISTS (
        SELECT 1 FROM (VALUES ('ROLE_USER'), ('ROLE_PARENT'), ('ROLE_INSTRUCTOR'), ('ROLE_STUDENT')) AS required(name)
        WHERE NOT EXISTS (SELECT 1 FROM jhi_authority a WHERE a.name = required.name)
    ) THEN
        RAISE EXCEPTION 'Run the application Liquibase migrations before this seed';
    END IF;

    FOR i IN 0..21 LOOP
        IF i = 0 THEN
            v_login := 'dev_parent';
            v_role := 'ROLE_PARENT';
            v_first_name := 'Parent';
        ELSIF i = 1 THEN
            v_login := 'dev_instructor';
            v_role := 'ROLE_INSTRUCTOR';
            v_first_name := 'Instructor';
        ELSIF i = 2 THEN
            v_login := 'dev_student';
            v_role := 'ROLE_STUDENT';
            v_first_name := 'Student';
        ELSE
            v_login := 'demo_class_student_' || lpad((i - 2)::text, 2, '0');
            v_role := 'ROLE_STUDENT';
            v_first_name := 'Student ' || lpad((i - 2)::text, 2, '0');
        END IF;

        INSERT INTO jhi_user (
            id, login, password_hash, first_name, last_name, email, activated,
            lang_key, created_by, created_date, last_modified_by, last_modified_date
        ) VALUES (
            nextval('sequence_generator'), v_login, v_password_hash, v_first_name, 'Demo',
            v_login || '@example.test', true, 'vi', 'demo_seed', now(), 'demo_seed', now()
        )
        ON CONFLICT (login) DO UPDATE
        SET password_hash = EXCLUDED.password_hash,
            activated = true,
            last_modified_by = 'demo_seed',
            last_modified_date = now();

        INSERT INTO jhi_user_authority (user_id, authority_name)
        SELECT u.id, authority.name
        FROM jhi_user u
        CROSS JOIN (VALUES ('ROLE_USER'), (v_role)) AS authority(name)
        WHERE u.login = v_login
        ON CONFLICT DO NOTHING;

        INSERT INTO user_profiles (id, user_id, grade_level, is_2_fa_enabled, instructor_status, updated_at)
        SELECT nextval('sequence_generator'), u.id,
               CASE WHEN v_role = 'ROLE_STUDENT' THEN 9 ELSE NULL END,
               false,
               CASE WHEN v_role = 'ROLE_INSTRUCTOR' THEN 'ACTIVE' ELSE NULL END,
               now()
        FROM jhi_user u WHERE u.login = v_login
        ON CONFLICT (user_id) DO NOTHING;

        UPDATE user_profiles SET is_2_fa_enabled = false,
            instructor_status = CASE WHEN v_role = 'ROLE_INSTRUCTOR' THEN 'ACTIVE' ELSE instructor_status END,
            updated_at = now()
        WHERE user_id = (SELECT id FROM jhi_user WHERE login = v_login);
    END LOOP;

    SELECT id INTO STRICT v_parent_id FROM jhi_user WHERE login = 'dev_parent';
    SELECT id INTO STRICT v_instructor_id FROM jhi_user WHERE login = 'dev_instructor';
    SELECT id INTO STRICT v_student_id FROM jhi_user WHERE login = 'dev_student';

    IF EXISTS (
        SELECT 1 FROM parent_student_links
        WHERE link_code = 'D20PAREN' AND (parent_id <> v_parent_id OR student_id <> v_student_id)
    ) THEN
        RAISE EXCEPTION 'Demo parent link code is already used by another relationship';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM parent_student_links
        WHERE parent_id = v_parent_id AND student_id = v_student_id AND status = 'LINKED' AND revoked_at IS NULL
    ) THEN
        INSERT INTO parent_student_links (
            id, link_code, status, linked_at, created_at, code_expires_at,
            confirmed_at, relationship_type, guardian_verification_status,
            parent_id, student_id, confirmed_by_id
        ) VALUES (
            nextval('sequence_generator'), 'D20PAREN', 'LINKED', now(), now(),
            now() + interval '1 year', now(), 'GUARDIAN', 'CONFIRMED',
            v_parent_id, v_student_id, v_parent_id
        );
    END IF;

    SELECT id, instructor_id INTO v_class_id, v_other_id
    FROM classes WHERE join_code = v_class_code;
    IF v_class_id IS NOT NULL AND v_other_id <> v_instructor_id THEN
        RAISE EXCEPTION 'Join code % belongs to another instructor', v_class_code;
    END IF;

    IF v_class_id IS NULL THEN
        v_class_id := nextval('sequence_generator');
        INSERT INTO classes (
            id, name, description, join_code, join_mode, max_students,
            current_students, curriculum_version, status, is_deleted,
            created_at, updated_at, instructor_id
        ) VALUES (
            v_class_id, '[DEMO] Toán 9 - Lớp 20 học sinh',
            'Lớp demo: giáo viên, học sinh, phụ huynh, bài được giao và kiểm tra.',
            v_class_code, 'INVITE_ONLY', 20, 0, 1, 'ACTIVE', false,
            now(), now(), v_instructor_id
        );
    ELSE
        UPDATE classes SET status = 'ACTIVE', is_deleted = false, max_students = 20,
            updated_at = now()
        WHERE id = v_class_id;
    END IF;

    -- One named student plus 19 supporting accounts = exactly 20 active members.
    FOR i IN 0..19 LOOP
        v_student_login := CASE WHEN i = 0 THEN 'dev_student'
            ELSE 'demo_class_student_' || lpad(i::text, 2, '0') END;
        SELECT id INTO STRICT v_other_id FROM jhi_user WHERE login = v_student_login;

        IF EXISTS (SELECT 1 FROM class_members WHERE study_class_id = v_class_id AND student_id = v_other_id) THEN
            UPDATE class_members SET status = 'ACTIVE', joined_at = coalesce(joined_at, now()),
                approved_at = coalesce(approved_at, now()), left_at = NULL, updated_at = now()
            WHERE study_class_id = v_class_id AND student_id = v_other_id;
        ELSE
            INSERT INTO class_members (
                id, status, joined_at, requested_at, applied_at, approved_at,
                updated_at, study_class_id, student_id
            ) VALUES (
                nextval('sequence_generator'), 'ACTIVE', now(), now(), now(), now(),
                now(), v_class_id, v_other_id
            );
        END IF;
    END LOOP;

    IF (SELECT count(*) FROM class_members WHERE study_class_id = v_class_id AND status = 'ACTIVE') <> 20 THEN
        RAISE EXCEPTION 'Demo class must have exactly 20 active students; check existing members';
    END IF;
    UPDATE classes SET current_students = 20 WHERE id = v_class_id;

    -- A published assignment appears in the parent's class detail panel.
    SELECT id INTO v_assignment_id FROM assignments
    WHERE study_class_id = v_class_id AND title = '[DEMO] Bài tập phương trình bậc nhất'
    ORDER BY id LIMIT 1;
    IF v_assignment_id IS NULL THEN
        v_assignment_id := nextval('sequence_generator');
        INSERT INTO assignments (
            id, title, instructions, due_at, max_score, allow_late,
            is_deleted, status, created_at, updated_at, study_class_id, assigned_by_id
        ) VALUES (
            v_assignment_id, '[DEMO] Bài tập phương trình bậc nhất',
            'Giải 2x + 3 = 11 và nộp lời giải trong mục Bài được giao.',
            now() + interval '14 days', 100, true, false, 'PUBLISHED',
            now(), now(), v_class_id, v_instructor_id
        );
    END IF;

    INSERT INTO assignment_students (id, assignment_id, student_id)
    SELECT nextval('sequence_generator'), v_assignment_id, member.student_id
    FROM class_members member
    WHERE member.study_class_id = v_class_id AND member.status = 'ACTIVE'
      AND NOT EXISTS (
          SELECT 1 FROM assignment_students recipient
          WHERE recipient.assignment_id = v_assignment_id AND recipient.student_id = member.student_id
      );

    -- One question is enough to exercise start -> answer -> submit -> parent result.
    SELECT id INTO v_exam_id FROM exams
    WHERE study_class_id = v_class_id AND title = '[DEMO] Kiểm tra phương trình bậc nhất'
    ORDER BY id LIMIT 1;
    IF v_exam_id IS NULL THEN
        v_bank_id := nextval('sequence_generator');
        INSERT INTO question_banks (id, name, visibility, created_at, updated_at, instructor_id, class_id)
        VALUES (v_bank_id, '[DEMO] Ngân hàng câu hỏi lớp 20', 'PRIVATE', now(), now(), v_instructor_id, v_class_id);

        v_question_id := nextval('sequence_generator');
        INSERT INTO questions (
            id, content, type, difficulty, explanation, is_deleted, source_type,
            visibility, version, created_at, updated_at, bank_id, created_by_id
        ) VALUES (
            v_question_id, 'Giải phương trình 2x + 3 = 11. x bằng bao nhiêu?',
            'SINGLE_CHOICE', 1, '2x = 8 nên x = 4.', false, 'INSTRUCTOR',
            'PRIVATE', 1, now(), now(), v_bank_id, v_instructor_id
        );
        INSERT INTO question_options (id, content, is_correct, order_index, question_id)
        VALUES
            (nextval('sequence_generator'), '2', false, 0, v_question_id),
            (nextval('sequence_generator'), '3', false, 1, v_question_id),
            (nextval('sequence_generator'), '4', true, 2, v_question_id),
            (nextval('sequence_generator'), '5', false, 3, v_question_id);

        v_exam_id := nextval('sequence_generator');
        INSERT INTO exams (
            id, title, duration_minutes, pass_score, max_attempts, shuffle_questions,
            status, is_deleted, opens_at, closes_at, result_release_mode,
            answer_release_mode, version, created_at, assessment_type,
            assessment_config, security_config, study_class_id, created_by_id
        ) VALUES (
            v_exam_id, '[DEMO] Kiểm tra phương trình bậc nhất', 20, 50, 2, false,
            'ACTIVE', false, now() - interval '1 hour', now() + interval '30 days',
            'IMMEDIATE', 'AFTER_SUBMIT', 1, now(), 'EXAM', '{}', '{}',
            v_class_id, v_instructor_id
        );
        INSERT INTO exam_questions (id, order_index, score, exam_id, question_id)
        VALUES (nextval('sequence_generator'), 0, 100, v_exam_id, v_question_id);
    END IF;

    RAISE NOTICE 'Demo class id %, instructor %, parent %, student %, members 20, assignment %, exam %',
        v_class_id, v_instructor_id, v_parent_id, v_student_id, v_assignment_id, v_exam_id;
END $$;

COMMIT;

-- Verify after the transaction:
SELECT c.id AS class_id, c.name, c.join_code, c.current_students,
       count(m.id) FILTER (WHERE m.status = 'ACTIVE') AS active_members
FROM classes c LEFT JOIN class_members m ON m.study_class_id = c.id
WHERE c.join_code = 'D20LUMI'
GROUP BY c.id, c.name, c.join_code, c.current_students;
