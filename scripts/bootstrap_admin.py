"""Promote an already verified account when no super administrator exists.

Run locally as the database owner, with PGHOST/PGPORT/PGUSER/PGDATABASE set.
Registration never accepts a role. Later promotions use the audited admin API.
"""
import argparse
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('email')
args = parser.parse_args()
subprocess.run(['psql', '-X', '-v', 'ON_ERROR_STOP=1', '-v', 'email='+args.email.strip().lower()],
               input="""
BEGIN;
SELECT pg_advisory_xact_lock(784219);
CREATE TEMP TABLE bootstrap_target ON COMMIT DROP AS
 SELECT id FROM account WHERE email=:'email' AND verified;
DO $$ BEGIN
 IF (SELECT count(*) FROM bootstrap_target) <> 1 THEN
  RAISE EXCEPTION 'Register and verify that account first';
 END IF;
 IF EXISTS(SELECT 1 FROM account WHERE role='SUPER_ADMIN') THEN
  RAISE EXCEPTION 'A super administrator already exists; use the operations dashboard';
 END IF;
END $$;
UPDATE account SET role='SUPER_ADMIN' WHERE id IN (SELECT id FROM bootstrap_target);
INSERT INTO operations_audit(actor_id,action,target)
 SELECT id,'BOOTSTRAP_SUPER_ADMIN',id::text FROM bootstrap_target;
COMMIT;
""", text=True, check=True)
