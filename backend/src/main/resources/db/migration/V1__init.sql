-- V1: initial multi-application schema storage.
-- Flyway is the sole owner of database schema changes.

CREATE TABLE applications (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(150) NOT NULL,
    description TEXT,
    category    VARCHAR(80),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_applications_name CHECK (btrim(name) <> '')
);

CREATE UNIQUE INDEX uq_applications_name_ci
    ON applications (lower(name));

CREATE TABLE schemas (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id UUID NOT NULL REFERENCES applications(id) ON DELETE CASCADE,
    page_name      VARCHAR(150) NOT NULL,
    page_order     INTEGER NOT NULL,
    schema_json    JSONB NOT NULL,
    version        INTEGER NOT NULL DEFAULT 1,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_schemas_page_name CHECK (btrim(page_name) <> ''),
    CONSTRAINT ck_schemas_order CHECK (page_order >= 0),
    CONSTRAINT ck_schemas_version CHECK (version >= 1),
    CONSTRAINT ck_schemas_object CHECK (jsonb_typeof(schema_json) = 'object'),
    CONSTRAINT uq_schemas_app_name UNIQUE (application_id, page_name),
    CONSTRAINT uq_schemas_app_order UNIQUE (application_id, page_order)
        DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE schema_versions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    schema_id       UUID NOT NULL REFERENCES schemas(id) ON DELETE CASCADE,
    version_number  INTEGER NOT NULL,
    page_name       VARCHAR(150) NOT NULL,
    schema_snapshot JSONB NOT NULL,
    change_summary  TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_schema_versions_number CHECK (version_number >= 1),
    CONSTRAINT ck_schema_versions_object CHECK (jsonb_typeof(schema_snapshot) = 'object'),
    CONSTRAINT uq_schema_versions UNIQUE (schema_id, version_number)
);

CREATE FUNCTION set_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_applications_updated
    BEFORE UPDATE ON applications
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TRIGGER trg_schemas_updated
    BEFORE UPDATE ON schemas
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Defence in depth for Supabase Data API roles. The migration remains usable
-- on plain local PostgreSQL where these Supabase roles do not exist.
ALTER TABLE applications ENABLE ROW LEVEL SECURITY;
ALTER TABLE schemas ENABLE ROW LEVEL SECURITY;
ALTER TABLE schema_versions ENABLE ROW LEVEL SECURITY;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON applications, schemas, schema_versions FROM anon;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON applications, schemas, schema_versions FROM authenticated;
    END IF;
END;
$$;
