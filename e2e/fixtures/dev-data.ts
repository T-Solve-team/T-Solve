import { Client } from 'pg';

/** The ACME Workspace of the dev profile (identity DevAccounts). */
const ACME_ID = '00000000-0000-4000-8000-0000000000a1';

/** The Solution the main flow works on: a new one for each run, so runs never meet each other's data. */
export function flowTicket(runId: string) {
  return { key: `E2E-${runId}`, title: `Badge printer ${runId} prints blank cards` };
}

export async function seedDevData(runId = process.env.E2E_RUN_ID ?? String(Date.now())): Promise<void> {
  const required = (name: string): string => {
    const value = process.env[name];
    if (!value) throw new Error(`missing dev database setting: ${name}`);
    return value;
  };
  const client = new Client({
    host: required('DB_HOST'),
    port: Number(required('DB_PORT')),
    database: required('DB_NAME'),
    // The owner, like the dev backend: the row guard shows DB_USER no row.
    user: required('DB_MIGRATION_USER'),
    password: required('DB_MIGRATION_PASSWORD'),
    connectionTimeoutMillis: 3_000,
  });
  await client.connect();
  try {
    await client.query('BEGIN');
    // The dev profile uses the single DB_* database; never create accounts or change existing rows.
    const alice = await client.query<{ id: string }>(
      "SELECT id FROM app_user WHERE email = $1 AND status = 'ACTIVE'",
      ['alice@acme.test'],
    );
    if (alice.rowCount !== 1) throw new Error('dev profile must seed active alice@acme.test first');
    await client.query(
      `INSERT INTO user_role (user_id, role, assigned_at)
       SELECT $1, role, now() FROM unnest($2::text[]) AS role
       ON CONFLICT (user_id, role) DO NOTHING`,
      [alice.rows[0].id, ['TICKET_RESOLVER', 'PROJECT_MANAGER']],
    );
    await client.query(
      `INSERT INTO department (name) VALUES ($1) ON CONFLICT (name) DO NOTHING`,
      ['E2E ACME'],
    );
    await client.query(
      `INSERT INTO project (department_id, jira_project_key)
       SELECT department_id, $1 FROM department WHERE name = $2
       ON CONFLICT (jira_project_key) DO NOTHING`,
      ['E2EACME', 'E2E ACME'],
    );
    await client.query(
      `INSERT INTO ticket (source_ticket_id, project_id, source, status, title,
                           symptoms, root_cause, resolution_steps, scope, writer_id)
       SELECT $1, public_id, 'MANUAL', 'PUBLISHED', 'ACME E2E smoke ticket',
              'Smoke fixture symptom', 'Smoke fixture cause', 'Smoke fixture resolution',
              'ACME local E2E', $2
       FROM project WHERE jira_project_key = $3
         AND NOT EXISTS (SELECT 1 FROM ticket WHERE status = 'PUBLISHED')
       ON CONFLICT (source_ticket_id, version) DO NOTHING`,
      ['E2E-ACME-1', alice.rows[0].id, 'E2EACME'],
    );
    // Workspace Setup asks for this once; without it every page leads there.
    await client.query(
      `INSERT INTO workspace (workspace_id, company_name, sign_in_provider, jira_site_address)
       SELECT $1, 'E2E ACME', 'GOOGLE', 'https://e2e-acme.atlassian.net'
       WHERE NOT EXISTS (SELECT 1 FROM workspace)`,
      [ACME_ID],
    );
    await client.query(
      `INSERT INTO project_membership (user_id, project_id, role_in_project)
       SELECT $1, public_id, 'PROJECT_MANAGER' FROM project WHERE jira_project_key = $2
       ON CONFLICT (user_id, project_id) DO NOTHING`,
      [alice.rows[0].id, 'E2EACME'],
    );
    // A Solution its readers reported as wrong: the start of the main flow.
    const { key, title } = flowTicket(runId);
    await client.query(
      `INSERT INTO ticket (source_ticket_id, project_id, source, status, title,
                           symptoms, root_cause, resolution_steps, scope, writer_id)
       SELECT $1, public_id, 'MANUAL', 'NEEDS_UPDATE', $2,
              'The printer feeds the card but prints nothing.', 'The ribbon is mounted the wrong way round.',
              'Turn the ribbon.', 'Reception', $3
       FROM project WHERE jira_project_key = $4`,
      [key, title, alice.rows[0].id, 'E2EACME'],
    );
    await client.query('COMMIT');
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    await client.end();
  }
}
