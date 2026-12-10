CREATE TABLE "devices" (
	"user_id" text NOT NULL,
	"id" text NOT NULL,
	"session_id" text NOT NULL,
	"platform" text NOT NULL,
	"form_factor" text NOT NULL,
	"app_version" text,
	"os_version" text,
	"encrypted_info" text,
	"encrypted_location" text,
	"location_nonce" text,
	"location_updated_at" timestamp,
	"is_primary" boolean DEFAULT false NOT NULL,
	"last_seen_at" timestamp,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL,
	CONSTRAINT "devices_user_id_id_pk" PRIMARY KEY("user_id","id")
);
--> statement-breakpoint
CREATE TABLE "location_sharing_settings" (
	"user_id" text PRIMARY KEY NOT NULL,
	"notify_on_look" boolean DEFAULT false NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "push_tokens" (
	"id" text PRIMARY KEY NOT NULL,
	"user_id" text NOT NULL,
	"device_id" text NOT NULL,
	"kind" text NOT NULL,
	"token" text NOT NULL,
	"environment" text,
	"capabilities" text[] DEFAULT '{}'::text[] NOT NULL,
	"locale" text,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL,
	CONSTRAINT "push_tokens_kind_token" UNIQUE("kind","token"),
	CONSTRAINT "push_tokens_device_kind" UNIQUE("user_id","device_id","kind")
);
--> statement-breakpoint
DROP TABLE "location_sharing_relationship" CASCADE;--> statement-breakpoint
DROP TABLE "tracked_device" CASCADE;--> statement-breakpoint
DROP TABLE "user_device" CASCADE;--> statement-breakpoint
ALTER TABLE "devices" ADD CONSTRAINT "devices_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "devices" ADD CONSTRAINT "devices_session_id_sessions_id_fk" FOREIGN KEY ("session_id") REFERENCES "public"."sessions"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "location_sharing_settings" ADD CONSTRAINT "location_sharing_settings_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "push_tokens" ADD CONSTRAINT "push_tokens_device_fk" FOREIGN KEY ("user_id","device_id") REFERENCES "public"."devices"("user_id","id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE UNIQUE INDEX "devices_one_primary" ON "devices" USING btree ("user_id") WHERE "devices"."is_primary";--> statement-breakpoint
CREATE UNIQUE INDEX "devices_session" ON "devices" USING btree ("session_id");