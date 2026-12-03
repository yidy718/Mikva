-- Suggest Edit / Report Issue: the description is optional (the suggested value / report type say enough).
ALTER TABLE corrections ALTER COLUMN description DROP NOT NULL;
ALTER TABLE mikvah_reports ALTER COLUMN description DROP NOT NULL;
