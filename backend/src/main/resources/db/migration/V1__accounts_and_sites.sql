CREATE TABLE cms.account (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    display_name varchar(80) NOT NULL CHECK (btrim(display_name) <> ''),
    email varchar(254) UNIQUE NOT NULL CHECK (email = lower(email)),
    password_hash text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE cms.site (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name varchar(100) NOT NULL CHECK (btrim(name) <> ''),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE cms.membership (
    site_id uuid NOT NULL REFERENCES cms.site(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES cms.account(id),
    role varchar(10) NOT NULL CHECK (role IN ('OWNER','EDITOR')),
    PRIMARY KEY (site_id, user_id)
);
CREATE UNIQUE INDEX one_owner ON cms.membership(site_id) WHERE role='OWNER';
CREATE INDEX membership_user ON cms.membership(user_id);

GRANT SELECT, INSERT ON cms.account, cms.site TO stellar_cms_app;
GRANT SELECT, INSERT, DELETE ON cms.membership TO stellar_cms_app;
