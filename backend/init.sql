CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE developers (
  id SERIAL PRIMARY KEY,
  name TEXT NOT NULL,
  court_cases INT DEFAULT 0,
  debt_amount NUMERIC DEFAULT 0,
  frozen_projects INT DEFAULT 0,
  source_note TEXT
);

CREATE TABLE complexes (
  id SERIAL PRIMARY KEY,
  name TEXT NOT NULL,
  developer_id INT REFERENCES developers(id),
  lat DOUBLE PRECISION,
  lon DOUBLE PRECISION,
  has_permit BOOLEAN,
  permit_source TEXT,
  status TEXT
);

CREATE TABLE zones (
  id SERIAL PRIMARY KEY,
  type TEXT NOT NULL,
  name TEXT,
  geom geometry(Polygon, 4326)
);

CREATE TABLE documents (
  id SERIAL PRIMARY KEY,
  developer_id INT REFERENCES developers(id),
  source_url TEXT,
  text TEXT,
  llm_json JSONB
);