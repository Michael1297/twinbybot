-- Full-text search over profiles for the web page (/profiles); run at every start by SearchIndexInitializer.
-- Statements are separated by @@: the trigger bodies contain ";". Every statement is idempotent.
-- rowid = profile.id. ai = reasons and red flags of all decisions on the profile.
-- unicode61 folds the case of Cyrillic too, but its remove_diacritics touches Latin only, so "ё" is stored as "е"
-- (the query is folded the same way in ProfileSearchService).

CREATE VIRTUAL TABLE IF NOT EXISTS profile_fts USING fts5(
    name, bio, raw_text, ai,
    tokenize = 'unicode61 remove_diacritics 2')
@@

CREATE TRIGGER IF NOT EXISTS profile_fts_insert AFTER INSERT ON profile BEGIN
    INSERT INTO profile_fts (rowid, name, bio, raw_text, ai)
    VALUES (NEW.id,
            replace(replace(coalesce(NEW.name, ''), 'ё', 'е'), 'Ё', 'Е'),
            replace(replace(coalesce(NEW.bio, ''), 'ё', 'е'), 'Ё', 'Е'),
            replace(replace(coalesce(NEW.raw_text, ''), 'ё', 'е'), 'Ё', 'Е'),
            '');
END
@@

CREATE TRIGGER IF NOT EXISTS profile_fts_decision_insert AFTER INSERT ON decision BEGIN
    UPDATE profile_fts
    SET ai = (SELECT replace(replace(group_concat(coalesce(d.reasons, '') || ' ' || coalesce(d.red_flags, ''), ' '),
                                     'ё', 'е'), 'Ё', 'Е')
              FROM decision d WHERE d.profile_id = NEW.profile_id)
    WHERE rowid = NEW.profile_id;
END
@@

CREATE TRIGGER IF NOT EXISTS profile_fts_decision_update AFTER UPDATE OF reasons, red_flags ON decision BEGIN
    UPDATE profile_fts
    SET ai = (SELECT replace(replace(group_concat(coalesce(d.reasons, '') || ' ' || coalesce(d.red_flags, ''), ' '),
                                     'ё', 'е'), 'Ё', 'Е')
              FROM decision d WHERE d.profile_id = NEW.profile_id)
    WHERE rowid = NEW.profile_id;
END
@@

-- Profiles stored before the index existed (or while it was missing): only those not in it yet.
INSERT INTO profile_fts (rowid, name, bio, raw_text, ai)
SELECT p.id,
       replace(replace(coalesce(p.name, ''), 'ё', 'е'), 'Ё', 'Е'),
       replace(replace(coalesce(p.bio, ''), 'ё', 'е'), 'Ё', 'Е'),
       replace(replace(coalesce(p.raw_text, ''), 'ё', 'е'), 'Ё', 'Е'),
       coalesce((SELECT replace(replace(group_concat(coalesce(d.reasons, '') || ' ' || coalesce(d.red_flags, ''), ' '),
                                        'ё', 'е'), 'Ё', 'Е')
                 FROM decision d WHERE d.profile_id = p.id), '')
FROM profile p
WHERE p.id NOT IN (SELECT rowid FROM profile_fts)
@@
