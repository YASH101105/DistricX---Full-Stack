# Booking reports and local delivery

Open /reports through Account, Business or Admin. Managers see only reservations linked to their assigned inventory and current role. Hosting an unrelated event at the same address does not grant access to its bookings. Administrators can see the platform report. Customers and support agents cannot read financial reports or retry delivery.

GET /api/v1/business/reports and GET /api/v1/admin/reports accept optional from and to dates in YYYY-MM-DD format. The default is the last 30 calendar days in India, including today. The maximum inclusive span is 366 days. Each response reads totals, daily groups and venue groups in one consistent PostgreSQL snapshot.

Amounts are simulated INR. Bookings are grouped by their original creation date in Asia/Kolkata. Refunds are the current refunds for those bookings, even if processed later. Retained payments equal simulated payments minus refunded payments. Gift credit and restored gift credit are separate. CSV download exports only the loaded aggregates. The total, daily and venue sections describe the same population, so avoid summing across sections.

GET /api/v1/admin/health shows database status, applied migrations, active holds and the local delivery backlog. GET /api/v1/admin/outbox returns at most 100 rows, with undelivered entries first. Failed directory creation and file writes count toward the ten-attempt limit. POST /api/v1/admin/outbox/{id}/retry resets failed attempts and records the action in the audit log. The worker retries on its next cycle. Delivered and already queued records reject retries. The UI does not disclose private message content or file paths.

Run `python3 scripts/test_reports.py` to check access, IST boundaries, refund arithmetic, delivery failure and recovery.
