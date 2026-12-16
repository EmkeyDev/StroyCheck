-- Схема базы (бывший init.sql). Для существующих баз этот файл пропускается (baseline-version: 2).
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE IF NOT EXISTS developers (
  id SERIAL PRIMARY KEY,
  name TEXT NOT NULL,
  court_cases INT DEFAULT 0,
  debt_amount NUMERIC DEFAULT 0,      -- долг по штрафам мэрии, сом
  frozen_projects INT DEFAULT 0,
  fine_protocols INT DEFAULT 0,       -- число протоколов о штрафах
  source_note TEXT
);

CREATE TABLE IF NOT EXISTS complexes (
  id SERIAL PRIMARY KEY,
  name TEXT NOT NULL,
  developer_id INT REFERENCES developers(id),
  address TEXT,
  lat DOUBLE PRECISION,
  lon DOUBLE PRECISION,
  in_blacklist BOOLEAN DEFAULT false, -- в списке незаконных строек Госстроя/мэрии
  permit_status TEXT,                 -- Да / Нет / Нет данных / Да (с отклонениями)...
  geo_violation TEXT,                 -- Нет / Да (описание)
  raw_facts TEXT,                     -- факты из источников (потом их читает LLM)
  source TEXT,
  status TEXT,
  issue_text TEXT,                    -- проблема, найденная в публикациях
  issue_weight INT DEFAULT 0,
  ai_summary TEXT                     -- ИИ-резюме для покупателя
);

CREATE TABLE IF NOT EXISTS zones (
  id SERIAL PRIMARY KEY,
  type TEXT NOT NULL,
  name TEXT,
  geom geometry(Polygon, 4326)
);

CREATE TABLE IF NOT EXISTS documents (
  id SERIAL PRIMARY KEY,
  developer_id INT REFERENCES developers(id),
  source_url TEXT,
  text TEXT,
  llm_json JSONB
);
