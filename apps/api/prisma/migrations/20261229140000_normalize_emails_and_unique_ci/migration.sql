-- Safely normalize existing email addresses to lowercase trimmed form
-- without overwriting or deleting any existing records.

-- 1. Normalize users.email only where no case-insensitive collision exists.
UPDATE "users" u
SET "email" = LOWER(TRIM(u."email"))
WHERE u."email" <> LOWER(TRIM(u."email"))
  AND NOT EXISTS (
    SELECT 1
    FROM "users" u2
    WHERE u2."id" <> u."id"
      AND LOWER(TRIM(u2."email")) = LOWER(TRIM(u."email"))
  );

-- 2. Normalize agent_registration_requests.email (non-unique history table).
UPDATE "agent_registration_requests"
SET "email" = LOWER(TRIM("email"))
WHERE "email" <> LOWER(TRIM("email"));

-- 3. Normalize email_otps.email.
UPDATE "email_otps"
SET "email" = LOWER(TRIM("email"))
WHERE "email" <> LOWER(TRIM("email"));

-- 4. Enforce case-insensitive uniqueness on users.email if no legacy duplicates exist.
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM "users"
    GROUP BY LOWER(TRIM("email"))
    HAVING COUNT(*) > 1
  ) THEN
    CREATE UNIQUE INDEX IF NOT EXISTS "users_email_lower_key"
      ON "users" (LOWER(TRIM("email")));
  ELSE
    RAISE NOTICE 'Skipped users_email_lower_key creation because duplicate case-insensitive emails exist; resolve duplicates manually.';
  END IF;
END $$;
