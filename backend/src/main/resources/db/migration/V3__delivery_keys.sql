CREATE TABLE cms.delivery_key (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    site_id uuid NOT NULL REFERENCES cms.site(id) ON DELETE CASCADE,
    label varchar(80) NOT NULL CHECK (btrim(label) <> ''),
    prefix varchar(12) NOT NULL,
    key_hash char(64) UNIQUE NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz
);
CREATE INDEX key_by_site ON cms.delivery_key(site_id);
GRANT SELECT, INSERT, UPDATE (revoked_at) ON cms.delivery_key TO stellar_cms_app;
