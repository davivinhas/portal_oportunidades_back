# Database migrations

Liquibase is the only mechanism that changes the database schema. Hibernate uses
`spring.jpa.hibernate.ddl-auto=validate` and never creates or updates database objects.

## Profiles

- `local`: local PostgreSQL from `compose.yaml`; Liquibase is enabled.
- `integration-test`: disposable PostgreSQL Testcontainer; Liquibase is enabled.
- `cloud`: shared Supabase database; Liquibase is disabled during application startup.

Start the local infrastructure with:

```bash
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Run unit tests independently of infrastructure:

```bash
./mvnw test
```

Run the database integration test in an isolated PostgreSQL 17 container:

```bash
./mvnw verify -Pintegration-tests
```

The integration test applies every changeset to a new database and verifies JPA persistence and
native PostgreSQL enums. The container is discarded after the test, so Supabase data is not read or
changed.

## Shared database procedure

Schema changes in Supabase are deliberate operations. First inspect the SQL generated from the
reviewed changelog, then apply it only after team approval:

```bash
./mvnw liquibase:updateSQL \
  -Dliquibase.url="$SUPABASE_DB_URL" \
  -Dliquibase.username="$SUPABASE_DB_USERNAME" \
  -Dliquibase.password="$SUPABASE_DB_PASSWORD"

./mvnw liquibase:update \
  -Dliquibase.url="$SUPABASE_DB_URL" \
  -Dliquibase.username="$SUPABASE_DB_USERNAME" \
  -Dliquibase.password="$SUPABASE_DB_PASSWORD"
```

Never use `liquibase:clean` against shared or Supabase databases. Never change the identity of an
already applied changeset; add a new versioned changeset instead.

## Rolling back the November profile and catalog changes

The rollback definitions for `20261128-opportunity-area-recruiter-profile` and
`20261129-persisted-domain-catalogs` restore the previous search vector and its GIN
index. Their forward SQL and changeset identities are unchanged.

When rolling back profiles, organization names are never invented for professors.
The old NOT NULL restriction is restored only when no organization name is null;
otherwise the column remains nullable to preserve existing records. Reapplying the
migrations is supported in either case.

Catalog rollback cannot represent custom codes in the previous fixed enums. It
therefore stops before converting columns or dropping catalogs if any opportunity
or recruiter still uses such a code. Review and explicitly map those records to
legacy codes before retrying; the rollback does not silently replace values.

`MigrationRollbackIT` exercises rollback and reapplication using disposable databases,
including profiles without organizations and rollback refusal for custom codes in use.

## Fixed selection workflow migration

`20261209-fixed-opportunity-selection` is additive. It preserves the old custom-stage
table and status history, initializes terminal applications as FINALIZED and active
applications as REVIEW. Previously recorded custom names do not imply completed
interviews and are not converted into progress. Rollback refuses to discard an
opportunity that progressed beyond REVIEW or a candidate currently in INTERVIEW.
