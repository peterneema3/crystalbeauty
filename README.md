# Crystal Beauty

A Spring Boot  project for salon appointment booking. Customers register, reserve a treatment, pay a simulated 25% deposit and manage their own appointments. Staff record a simulated reception balance payment after the scheduled end and mark the treatment completed. Administrators manage staff accounts and can delete unused treatments.

All payments and refunds are simulations. No payment-provider account, actual card details or real money is used.

## Requirements

- Java JDK 21, available on PATH (`java -version`).
- PostgreSQL running locally or reachable through DB_URL.
- pgAdmin or another SQL client for database setup and sample data.
- Internet access for the first Maven Wrapper/dependency download. Maven itself does not need to be separately installed.

## Existing installation

Keep the existing database and accounts. Use the existing environment variables and copy the updated source files. This Delete feature does not require new database columns.

To add a disposable treatment for the Delete demonstration, run the full `db/add-delete-demo.sql` script against the existing database. It creates one new sample treatment using an existing professional and leaves existing records unchanged. Then open `/admin/treatments` as an administrator and review its deletion.

## Fresh installation without IntelliJ

The following Windows PowerShell walkthrough uses a NEW database called `crystal_beauty_demo`. It leaves an existing `crystal_beauty` database intact. The default application URL points to crystal_beauty, so the walkthrough explicitly sets DB_URL to the new database.

### 1. Create an empty database

In pgAdmin, open Query Tool while connected to the existing `postgres` maintenance database and run this statement once, without BEGIN/COMMIT:

```sql
CREATE DATABASE crystal_beauty_demo;
```

If the database already exists, use it only if it is your intended demonstration database. Do not drop an existing database to repeat this walkthrough.

### 2. Open PowerShell in the project directory

The directory must contain pom.xml, mvnw.cmd and src.

```powershell
java -version
.\mvnw.cmd clean package
```

The build compiles the code, runs the automated tests and creates the executable JAR. Tests use an isolated H2 database and do not require your PostgreSQL data or bootstrap password.

The current source contains 150 tests. Continue only after BUILD SUCCESS with no failed tests. For tests alone, use `.\mvnw.cmd test`.

### 3. Supply configuration in that same PowerShell window

Use the PostgreSQL username that owns/can access the new database. The example uses postgres. Password prompts below hide your input; their actual values are not stored in this README.

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/crystal_beauty_demo'
$env:DB_USERNAME = 'postgres'
$databaseSecret = Read-Host 'Your local PostgreSQL password' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $databaseSecret).Password

$env:APP_BOOTSTRAP_ADMIN_EMAIL = 'admin@crystalbeauty.test'
$administratorSecret = Read-Host 'Choose a website administrator password of 12 to 128 characters' -AsSecureString
$env:APP_BOOTSTRAP_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $administratorSecret).Password
```

The website administrator password is separate from the PostgreSQL password. No real mailbox is required for the local administrator address.

IntelliJ Run Configuration environment variables do not automatically transfer to this separate PowerShell window. These variables apply to this terminal session and its child processes.

### 4. Start once to create the schema and first administrator

Stop any IntelliJ-run instance using port 8080, then:

```powershell
java -jar target/crystalbeauty-0.0.1-SNAPSHOT.jar
```

Wait for the successful startup and initial-administrator message. The development `ddl-auto=update` setting creates/updates tables; it does not create the PostgreSQL database or populate the catalogue.

Stop this first run with Ctrl+C. Remove the bootstrap password from the terminal environment:

```powershell
Remove-Item Env:\APP_BOOTSTRAP_ADMIN_PASSWORD -ErrorAction SilentlyContinue
```

The administrator remains saved with a PBKDF2 hash. The bootstrap process never resets an existing administrator password. APP_BOOTSTRAP_ADMIN_EMAIL is only used for creating the first administrator, not renaming an existing one.

### 5. Add fictional sample catalogue data

In pgAdmin, refresh Databases, select `crystal_beauty_demo`, and open its Query Tool. Execute the whole `db/seed-demo.sql` file.

The script supplies Neema Peter, Nicole and Keys, seven example treatments, and one disposable treatment named Demo treatment for deletion. The amounts are fictional demonstration prices. No customer accounts, passwords or appointments are seeded.

Matching professionals/treatments are not duplicated on rerun, and existing prices are never overwritten. Use this file for the fresh demonstration setup; use add-delete-demo.sql when you only need one Delete example in an existing catalogue.

### 6. Run the JAR again and use the website

```powershell
java -jar target/crystalbeauty-0.0.1-SNAPSHOT.jar
```

Open http://localhost:8080/services and http://localhost:8080/login. Sign in as the initial administrator using the password you chose. Create a staff account under Manage accounts. Register customers through the normal Register page.

The sample data supports normal bookings Wednesday to Sunday, 08:00-19:00, in Dublin time. A reservation is held for 15 minutes while awaiting its demo deposit. Eligible out-of-hours bridal/editorial bookings with Neema require at least 21 days' notice.

### 7. Optional already-ended reception example

Register an enabled CUSTOMER first. In db/reception-demo.sql, replace YOUR_CUSTOMER_EMAIL with that customer's email and run the complete script against the demonstration database.

It creates an already-ended appointment with a simulated paid deposit. Open its returned reference from Reception appointments as staff/admin, record the remaining simulated payment and mark it completed. The scheduled end must have been reached before those actions are available.

For a Botox treatment with a returning price, completion counts toward that same customer's later returning-price eligibility. Re-running the fixture keeps the same appointment for that customer/service; it does not reset a settled/completed fixture.

## Permissions and CRUD demonstration

| Account | Main permissions |
| --- | --- |
| Customer | Own bookings, demo deposit, cancellation and receipts |
| Staff | Reception list, simulated balance settlement and completion |
| Administrator | Staff account management, enable/disable, reception functions and unused-treatment deletion |

- Create: customer registration, staff creation and appointment reservation.
- Read: catalogue, My appointments, reception list and management pages.
- Update: payment/status changes, completion and enabled flags.
- Delete: administrator confirms deletion of an unused treatment through Manage treatments.

HTML forms use POST for deletion with CSRF protection. The service performs the actual database deletion. Treatments referenced by ANY appointment, including cancelled/completed history, cannot be deleted. Professional locking coordinates booking with deletion, and database foreign keys provide an additional constraint. Deletion events log record/account IDs without credentials.

Disabling an account blocks new logins. Existing sessions continue until sign-out/expiry. New reception writes and treatment deletion also reload the account to check enabled status and role.

## Configuration and troubleshooting

| Setting | Purpose |
| --- | --- |
| DB_URL | JDBC URL; default jdbc:postgresql://localhost:5432/crystal_beauty |
| DB_USERNAME | PostgreSQL login; default postgres |
| DB_PASSWORD | PostgreSQL password supplied externally |
| APP_BOOTSTRAP_ADMIN_EMAIL | Initial website admin email; default admin@crystalbeauty.test |
| APP_BOOTSTRAP_ADMIN_PASSWORD | Creates the first admin only; 12-128 characters |

To use another port without changing source or rebuilding:

```powershell
java -jar target/crystalbeauty-0.0.1-SNAPSHOT.jar --server.port=9090
```

Then browse http://localhost:9090/services.

- Connection refused: check PostgreSQL and the host/port in DB_URL.
- Password authentication failed: check the PostgreSQL credentials in this terminal.
- Empty catalogue: check the selected database and whether seed-demo.sql was run after table creation.
- JAR not found: check BUILD SUCCESS, the target directory and the actual generated filename.
- Website admin login fails: bootstrap does not reset an existing password; check its email, role and enabled flag without exposing password hashes.
- 403 on a form: check the signed-in role and CSRF/session state; keep CSRF protection enabled.
- Future reception appointment: payment/completion become available at the scheduled end.

The H2 create-drop settings are only in src/test/resources/application.properties. The main application uses PostgreSQL. This project uses development schema update; deployment to a real production service would need controlled migrations and a deliberate production configuration.

## Evidence and source submission

Use docs/DEMO_CHECKLIST.md for the browser, debugger, Network and JAR demonstration. Record your own actual results; do not treat a checklist as evidence that you performed each action.

Keep the local Git repository and commit source changes. For a source ZIP, copy src, db, docs, .mvn, pom.xml, mvnw, mvnw.cmd, README.md, .gitignore and .gitattributes to a separate export folder. Exclude .idea, target, .git, .env files and database backups. Check that .mvn/wrapper/maven-wrapper.properties is included. Supply repository access or a JAR separately if the lecturer asks for it.

Never include actual passwords, session identifiers or payment keys in source, screenshots or a submission package.