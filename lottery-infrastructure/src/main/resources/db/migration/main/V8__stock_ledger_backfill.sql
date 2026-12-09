-- Version 7 started the claimed count from the remaining stock last shown, which can be stale or missing.
-- Activities that exist now start their ledger again from the participations actually recorded in the user
-- databases, on their first claim; until then they take no claim. Activities created later start at zero.
ALTER TABLE activity ADD COLUMN stock_ledger_ready BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE activity SET stock_ledger_ready = FALSE;
