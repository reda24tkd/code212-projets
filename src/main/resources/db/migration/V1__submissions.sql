CREATE TABLE submission (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  project varchar(100) NOT NULL,
  revision char(40) NOT NULL CHECK (revision ~ '^[0-9a-f]{40}$'),
  status varchar(20) NOT NULL CHECK (status IN ('VERIFYING','TO_FIX','VERIFIED','DEPLOYING','READY','DEPLOY_FAILED')),
  build_number varchar(100),
  passed boolean,
  approved_digest varchar(71) CHECK (approved_digest ~ '^sha256:[0-9a-f]{64}$'),
  attested_digest varchar(71) CHECK (attested_digest ~ '^sha256:[0-9a-f]{64}$'),
  product_label boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  ready_at timestamptz,
  UNIQUE(project, revision),
  CHECK (NOT product_label OR status = 'READY')
);
CREATE TABLE submission_event (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  submission_id bigint NOT NULL REFERENCES submission(id),
  kind varchar(30) NOT NULL,
  happened_at timestamptz NOT NULL DEFAULT now()
);

THIS IS AN INVALID MIGRATION;
