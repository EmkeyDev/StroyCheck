-- Миграция V3: источники новостей, собранные статьи и очередь модерации разборов ИИ.
-- База работает на baseline-version: 2 (таблицы developers, complexes, zones, documents уже существуют).

CREATE TABLE IF NOT EXISTS news_sources (
    id BIGSERIAL PRIMARY KEY,
    name TEXT NOT NULL,
    url TEXT NOT NULL UNIQUE,
    source_type TEXT NOT NULL DEFAULT 'RSS', -- RSS | WEB | MANUAL
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    last_fetched_at TIMESTAMPTZ,
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS news_articles (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT REFERENCES news_sources(id) ON DELETE SET NULL,
    external_url TEXT,
    content_hash TEXT NOT NULL UNIQUE, -- SHA-256 для отсечения дублей при ежедневном сборе
    title TEXT,
    raw_text TEXT NOT NULL,
    published_at TIMESTAMPTZ,
    fetched_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    processing_status TEXT NOT NULL DEFAULT 'NEW', -- NEW | PARSED | SKIPPED | FAILED
    processing_error TEXT
);

CREATE TABLE IF NOT EXISTS moderation_items (
    id BIGSERIAL PRIMARY KEY,
    article_id BIGINT NOT NULL REFERENCES news_articles(id) ON DELETE CASCADE,
    complex_id INT REFERENCES complexes(id) ON DELETE SET NULL, -- совпадает с complexes.id (INT) из V1
    proposed_complex_name TEXT,
    proposed_address TEXT,
    extracted_facts TEXT NOT NULL,
    reason_text TEXT NOT NULL,
    reason_weight INT NOT NULL DEFAULT 0,
    reason_source TEXT,
    manager_question TEXT,
    suggested_in_blacklist BOOLEAN,
    suggested_permit_status TEXT,
    suggested_geo_violation TEXT,
    ai_confidence NUMERIC(4, 3),
    status TEXT NOT NULL DEFAULT 'PENDING', -- PENDING | APPROVED | REJECTED
    moderator_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_news_articles_status_fetched
    ON news_articles(processing_status, fetched_at DESC);

CREATE INDEX IF NOT EXISTS idx_moderation_items_status_created
    ON moderation_items(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_moderation_items_complex_id
    ON moderation_items(complex_id);