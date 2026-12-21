CREATE TABLE cms.page (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    site_id uuid NOT NULL REFERENCES cms.site(id) ON DELETE CASCADE,
    title varchar(160) NOT NULL CHECK (btrim(title) <> ''),
    slug varchar(140) NOT NULL CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    body text NOT NULL CHECK (length(body) <= 100000),
    version bigint NOT NULL DEFAULT 1,
    updated_by uuid NOT NULL REFERENCES cms.account(id),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(site_id, slug),
    UNIQUE(site_id, id)
);
CREATE INDEX page_updated ON cms.page(site_id, updated_at DESC);
-- Delivery reads from this snapshot, never from work in progress.
CREATE TABLE cms.publication (
    site_id uuid NOT NULL,
    page_id uuid PRIMARY KEY,
    title varchar(160) NOT NULL,
    slug varchar(140) NOT NULL,
    body text NOT NULL,
    version bigint NOT NULL,
    published_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(site_id, slug),
    FOREIGN KEY (site_id, page_id) REFERENCES cms.page(site_id, id) ON DELETE CASCADE
);
GRANT SELECT, INSERT, UPDATE, DELETE ON cms.page, cms.publication TO stellar_cms_app;
