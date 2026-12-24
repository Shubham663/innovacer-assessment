v1 field	v2 field	Notes
member_key	member_id	Same ID values
first_name, last_name	(removed)	Names are no longer sent in v2
sex	demographics.sex    -
birth_year	demographics.birth_year -
preferred_language	demographics.language	Now ISO codes (en, es)
phone	demographics.phone  -
care_manager	assignment.care_manager	Can be null
risk_score	risk.score  -
open_gaps	care_gaps	Array of measure codes
last_contact_at	last_contact.at -
last_contact_outcome	last_contact.outcome    -
outreach_consent	preferences.outreach.consent	Values renamed: see the source team's changelog (not yet published)
enrollment_status	coverage.status -
(none)	record_updated_at	New. UTC timestamp of the last change
(none)	schema_version (envelope)	"2.0"
