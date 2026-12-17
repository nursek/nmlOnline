ALTER TABLE public.players ADD COLUMN kind character varying(20) NOT NULL DEFAULT 'HUMAN';
ALTER TABLE public.players ADD CONSTRAINT players_kind_check CHECK (kind IN ('HUMAN', 'COMPUTER'));

ALTER TABLE public.players ADD COLUMN turn_ready_turn integer;

ALTER TABLE public.boards ADD COLUMN auto_resolve boolean NOT NULL DEFAULT false;
