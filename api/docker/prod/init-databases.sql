-- Corre una sola vez, cuando el volumen de PostgreSQL está vacío.
CREATE DATABASE nexo_authentication;
CREATE DATABASE nexo_notification;
CREATE DATABASE nexo_topic;
CREATE DATABASE nexo_subscription;
CREATE DATABASE nexo_content;
CREATE DATABASE nexo_delivery;

-- content y delivery guardan embeddings.
\connect nexo_content
CREATE EXTENSION IF NOT EXISTS vector;
\connect nexo_delivery
CREATE EXTENSION IF NOT EXISTS vector;
