CREATE TABLE "account_deletion_notices" (
	"id" text PRIMARY KEY NOT NULL,
	"handle" text NOT NULL,
	"peer_domain" text NOT NULL,
	"attempts" integer DEFAULT 0 NOT NULL,
	"next_attempt_at" timestamp DEFAULT now() NOT NULL,
	"last_error" text,
	"created_at" timestamp DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE UNIQUE INDEX "account_deletion_notices_handle_peer_uq" ON "account_deletion_notices" USING btree ("handle","peer_domain");--> statement-breakpoint
CREATE INDEX "account_deletion_notices_next_attempt_idx" ON "account_deletion_notices" USING btree ("next_attempt_at");