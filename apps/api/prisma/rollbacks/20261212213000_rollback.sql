-- Rollback script for 20261212213000_admin_username_agent_requests
DROP TABLE IF EXISTS "agent_registration_requests";
DROP INDEX IF EXISTS "users_username_lower_uq";
DROP INDEX IF EXISTS "users_username_key";
ALTER TABLE "users" DROP COLUMN IF EXISTS "username";
DROP TYPE IF EXISTS "AgentRequestStatus";
