CREATE TABLE IF NOT EXISTS pacientes (
 id uuid PRIMARY KEY, datos jsonb NOT NULL, nivel text NOT NULL, sla_minutos int NOT NULL,
 estado text NOT NULL DEFAULT 'REGISTRADO', escalado boolean NOT NULL DEFAULT false,
 fecha_registro timestamptz DEFAULT now(), desde timestamptz DEFAULT now(),
 consulta timestamptz, version int DEFAULT 1, correlacion text NOT NULL
);
CREATE INDEX IF NOT EXISTS registrados ON pacientes(fecha_registro);
CREATE TABLE IF NOT EXISTS auditoria (
 secuencia bigserial PRIMARY KEY, instante timestamptz DEFAULT now(), paciente uuid NOT NULL,
 anterior text, nuevo text NOT NULL, tipo text NOT NULL, nivel text NOT NULL,
 version int NOT NULL, correlacion text NOT NULL, publicado boolean DEFAULT false,
 UNIQUE(paciente, version)
);
CREATE INDEX IF NOT EXISTS pendientes ON auditoria(secuencia) WHERE NOT publicado;
