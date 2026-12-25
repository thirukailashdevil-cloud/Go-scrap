-- Rollback for 20261225180000_otp_challenges_msg91

DROP TABLE IF EXISTS "otp_challenges";

ALTER TABLE "users"
  DROP COLUMN IF EXISTS "is_phone_verified";

DROP TYPE IF EXISTS "OtpChannel";
