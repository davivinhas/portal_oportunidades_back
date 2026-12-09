# Candidate filters and in-app notifications

## Candidate filters

`GET /api/recruiters/{recruiterId}/opportunities/{opportunityId}/applications`
accepts `name`, `course`, `semesterFrom`, `semesterTo`, `status`, `page`, and `size`.
The authenticated, authorized recruiter must own the opportunity.

Name and course use case-insensitive literal substring matching (maximum 150
characters each); `%`, `_`, and backslash are literal characters. Blank strings
are ignored. All supplied filters combine with AND before pagination. Semester
bounds are inclusive, between 1 and 32767, and must be ordered. A missing semester
does not match an active semester bound. Pagination is zero-based, size 1–100,
ordered by application time and ID descending. Invalid input returns HTTP 400.

`UNDER_REVIEW` is the existing application status and includes interview candidates;
selection stage is not an additional MVP filter. The fixed stages remain REVIEW,
INTERVIEW, FINALIZED.

The frontend retains selected application IDs across pages and filters, shows the
number outside the current view, and resets the page when filters change. Filters
only change the visible list. Stage preview/confirmation still considers every
active candidate in the current stage, including hidden candidates. Unselected
active candidates are rejected only after the existing confirmation flow.

## Notification API

All endpoints require the authenticated student matching `{studentId}`:

| Method | Path | Behavior |
| --- | --- | --- |
| GET | `/api/students/{studentId}/notifications` | Own notifications, newest first; `page`, `size`, `unreadOnly` |
| GET | `/api/students/{studentId}/notifications/unread-count` | `{ "count": number }` |
| PUT | `/api/students/{studentId}/notifications/{notificationId}/read` | Mark owned item as read, HTTP 204 |
| PUT | `/api/students/{studentId}/notifications/read-all` | Mark own current items as read, HTTP 204 |

Listing uses zero-based pagination (size 1–100) and returns `items`, `page`, `size`,
`totalElements`, `totalPages`, and `hasNext`. GET responses use `Cache-Control:
no-store`. Cookie authentication mutations require the existing CSRF mechanism.
Another student's route returns 403; another user's notification ID returns 404.
Read operations are idempotent.

Each item contains `id`, `kind`, `title`, `message`, `sentAt`, `read`,
`opportunityId`, `applicationId`, and `opportunityAvailable`. Legacy rows may have
no kind or target. Links are built by the frontend from these IDs, not from stored
URLs. The student notification page and header count refresh every 30 seconds
while active; read operations invalidate both queries immediately.

## Generation rules

- Concluding review notifies each advancing student (`APPLICATION_INTERVIEW`)
  and each rejected student (`APPLICATION_REJECTED`).
- Concluding interview notifies each approved/rejected student
  (`APPLICATION_APPROVED` / `APPLICATION_REJECTED`).
- Cancelled applications, previews, registration closure, and failed confirmations
  generate no notification. Students do not receive a notification for cancelling
  their own applications.
- Publishing a draft notifies its recruiter's current followers
  (`OPPORTUNITY_PUBLISHED`). Draft creation/editing and subsequent edits do not
  generate notices. Following after publication is not retroactive. Unfollowing
  stops future publication notices and preserves existing ones.
- Notification content retains the opportunity title and recruiter name at the
  event. Application notices link to the student's application. Publication
  notices preserve their content if the opportunity becomes closed/unavailable;
  the UI explains unavailability instead of offering an invalid destination.
- Only in-app delivery exists in this MVP. There is no email transport, semantic
  recommendation engine, or separate notification preference for following.

Generation joins the business transaction (MANDATORY propagation). A rollback
undoes both changes and notifications. A unique `(usuario_id, event_key)` constraint
and PostgreSQL `ON CONFLICT DO NOTHING` prevent duplicate delivery to a recipient.
Follower notices use a single INSERT SELECT rather than loading all followers.

## Migration and verification

`z20261210-in-app-notifications.yaml` extends the existing notification table,
preserves legacy rows, widens messages to text, and adds event/target columns and
indexes. Rollback refuses to discard delivered events or truncate long messages.
No shared database migration is performed by automated verification.

```sh
./mvnw test
./mvnw verify -Pintegration-tests
```

The second command requires Docker and disposable PostgreSQL 17 Testcontainers.
Tests cover filter composition/pagination, ownership, read operations, CSRF,
selection rollback/deduplication, follower timing, publication concurrency, and
migration preservation/rollback guards.
