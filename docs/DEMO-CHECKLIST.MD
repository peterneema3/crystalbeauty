# Crystal Beauty demonstration checklist

Use a school demonstration database. Capture your own results after a successful local build. The items below are instructions, not completed evidence.

## Build and run outside IntelliJ

1. Open a terminal in the folder containing pom.xml.
2. Run `.\mvnw.cmd clean package` and capture the actual BUILD SUCCESS and test totals.
3. Stop the IntelliJ-run application.
4. Supply database environment variables in the same terminal using README.md's hidden-input prompts.
5. Run `java -jar target/crystalbeauty-0.0.1-SNAPSHOT.jar`.
6. Capture the startup success and show the website working from this JAR process.
7. Keep PostgreSQL running. It is not included inside the application JAR.

## CRUD and account permissions

1. Register a customer, sign in, book a valid future treatment and pay a successful simulated deposit.
2. Show the saved price, deposit, confirmation and payment reference in My appointments.
3. Try another customer's private operation using the permission tests, or explain the existing ownership tests.
4. Show customer cancellation and the >=48-hour deposit refund rule. Use the boundary tests for exactly 48 hours and just inside the deadline.
5. Sign in as administrator, create staff and demonstrate disable -> failed NEW login -> enable -> successful login.
6. Show that a customer and staff member cannot open /admin/treatments.
7. As administrator, open Manage treatments. For the disposable demo treatment, open Review deletion.
8. First choose Keep treatment and return: the record remains.
9. Review it again, select the confirmation checkbox and Delete treatment. Refresh and show it has disappeared from both management and the catalogue.
10. Use a treatment with an appointment to show deletion is blocked. Cancelled and completed history also remains protected.
11. As staff, open an ended confirmed demo booking, record its remaining simulated payment and complete it. Show the customer's receipt and zero remaining balance.
12. Show that the same receipt and completion times remain after a repeated action. Use the simultaneous-request tests as automated evidence against duplicate recording.

## IntelliJ debugger

1. Stop the JAR process before starting IntelliJ on the same port.
2. Set a breakpoint in AdminTreatmentService.deleteUnused at the appointment-count check.
3. Start CrystalbeautyApplication with Debug.
4. As administrator, confirm deletion of an unused demonstration treatment.
5. Inspect id and professionalId. Step Over the count query and explain why zero history allows deletion.
6. Resume and show the deletion result and application log event. The log reports record/account IDs, not credentials.
7. Repeat with a used treatment if needed: the service rejects it and the controller provides a meaningful message.
8. Be ready to explain Step Over, Step Into, Resume, the first relevant application line in an exception, and how you determined the cause of an actual problem.

The earlier stray x at the end of ReceptionPaymentWebTest was a compilation error. Remove it in the final source; do not leave deliberate defects in the submission. A compilation error is different from a runtime exception or an incorrect business result.

## Browser Developer Tools

1. Open Developer Tools -> Network and clear the request list.
2. Submit the Delete confirmation as administrator.
3. Select POST /admin/treatments/{id}/delete.
4. Show the request method, URL, 302 redirect and following GET /admin/treatments returning 200.
5. Explain that a redirect after successful POST is normal.
6. Explain that a missing CSRF token or insufficient role can produce 403 before the controller is called. The automated tests check both cases; keep CSRF enabled.

Do not expose Cookie/Set-Cookie values, CSRF token values, passwords or other sensitive headers/form data in screenshots. Crop/redact screenshots if needed.

## Testing explanations

- Unit test: isolates business behaviour using Mockito, such as the booking recheck after a concurrent deletion.
- Integration test: exercises controllers, security, services and the isolated H2 database.
- Manual browser journey: checks rendered forms and navigation with the real local PostgreSQL installation.
- The current source has 150 tests; passing them verifies their scenarios and does not prove that every possible defect is absent.
- New tests cover deletion permissions, CSRF, confirmation, protected history, repeated deletion, booking/deletion coordination and idempotent non-overwriting sample data.

## Git and package checks

1. Run `git status --short` and inspect the changed filenames.
2. Stage the intended source/docs/SQL changes, inspect `git diff --cached --name-only`, then make a meaningful commit.
3. Show actual Git history. Do not claim commits or evidence you did not produce.
4. Build a separate source export instead of deleting .git from the working project.
5. Open the export and check src, db, docs, .mvn, the wrappers, pom.xml and README are present.
6. Check .idea, target, .git, .env and database backups are absent from the source export.
7. Follow the lecturer's current submission format, deadline and AI-use instructions.