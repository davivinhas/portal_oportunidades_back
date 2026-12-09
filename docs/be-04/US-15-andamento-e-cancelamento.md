# US-15 — Application tracking and selection

## Fixed selection stages

The functional decision approved on 2026-12-09 defines REVIEW (Em análise), INTERVIEW
(Entrevista), and FINALIZED. The fixed sequence belongs to each opportunity; each
application stores its current position. The frontend displays final results as
Aprovado, Reprovado, or Cancelado without a Finalizado prefix. Interviews and
assessments take place outside this platform.

New applications start in REVIEW with SUBMITTED status. Concluding review advances
selected active candidates to INTERVIEW with UNDER_REVIEW status, and rejects all
remaining active candidates in REVIEW. Concluding interview approves selected
candidates and rejects the remaining active candidates in INTERVIEW. Terminal
applications move to FINALIZED and cannot be reopened or selected again.

## Recruiter API

All routes below require the authenticated, authorized recruiter who owns the opportunity.
Base path: `/api/recruiters/{recruiterId}/opportunities/{opportunityId}`.

- `GET /selection`: fixed stages, current stage, registration closure, eligibility count and whether the stage may conclude.
- `POST /selection/registrations/close`: blocks new applications without closing the selection process. Idempotent.
- `POST /selection/preview`: accepts `{"selectedApplicationIds":[1,2]}` and returns selected and rejected candidate IDs/names, the current stage, `confirmationToken`, and `expiresAt`.
- `POST /selection/confirm`: accepts the same selected IDs and the returned confirmation token. All stage outcomes commit in one transaction.
- `GET /applications`: paginated candidates with an optional status filter and professional experiences ordered by start date descending and ID ascending. Missing experiences return an empty array. One batch loads experiences for the current page.
- `GET /applications/{applicationId}/candidate`: candidate profile limited to name, email, course, semester, summary, skills, interests and experiences. Phone and registration number are excluded.
- `GET /applications/{applicationId}/status-history`: existing status history.

The individual `PATCH /applications/{applicationId}/status` and editable
`/applications/{applicationId}/stages` endpoints are retired. Legacy custom stage
records remain in the database for preservation; they do not drive the fixed flow.

## Preview and confirmation rules

Review cannot conclude while registrations are open. The recruiter may close them
explicitly or wait until the registration deadline. Existing closed opportunities
can still conduct selection. Finalizing interview also closes the opportunity.

Selections persist across pages in the interface. The preview includes every active
candidate in the current opportunity stage, including those outside the displayed
page or filters. Empty selection is allowed; the dialog explicitly warns that all
active candidates in the stage will be rejected. Cancelled and finalized candidates
are excluded. An empty stage can conclude with no candidate changes.

A preview expires after five minutes. Its HMAC signature is scoped to the opportunity,
recruiter, selected IDs, opportunity state/version and the versions/statuses/stages
of its applications. A changed selection, expired preview or concurrent change
returns HTTP 409 and requires a fresh preview. Preview does not mutate data.

Confirmation locks the opportunity first and its applications in ID order. Admissions
use the same opportunity lock. Concurrent confirmations cannot conclude twice;
concurrent cancellations either invalidate the preview or wait and respect the final
result. All updates roll back on failure.

## Student API and privacy

- `GET /api/students/{studentId}/applications`: own applications with current stage and status.
- `GET /api/students/{studentId}/applications/{applicationId}`: own application details.
- `GET /api/students/{studentId}/applications/{applicationId}/selection`: ordered fixed stages, current stage, opportunity stage and current status.
- `POST /api/students/{studentId}/applications/{applicationId}/cancel`: cancellation while active. Repeated cancellation is idempotent. Cancellation preserves the application and prevents a second application to the same opportunity.

The authenticated student must match the route. A missing application or one belonging
to another student returns 404. The former `/api/public/students/{studentId}` endpoint
is removed; public recruiter profiles remain available. Private candidate and tracking
responses use `Cache-Control: no-store`.

## Migration and tests

`z20261209-fixed-opportunity-selection.yaml` adds opportunity/application stage columns,
registration closure, constraints and an index. Existing terminal statuses migrate to
FINALIZED; other applications start in REVIEW without inventing interview progress.
Legacy custom stages and status history are preserved. Rollback refuses to discard
progressed selections without an explicit recovery plan.

Tests cover both transitions, empty selections, pagination-wide rejection, cancellation,
expired/forged/stale confirmations, concurrent confirmation, ownership, CSRF, real HTTP
401/403 responses, and migration preservation/rollback guards.
