UPDATE gcw_profiles
SET archive=JSON_SET(archive, '$.goalsByYear', JSON_OBJECT(
    CAST(YEAR(CONVERT_TZ(UTC_TIMESTAMP(), '+00:00', '+08:00')) AS CHAR), JSON_EXTRACT(archive, '$.goals')))
WHERE JSON_TYPE(JSON_EXTRACT(archive, '$.goals'))='ARRAY'
  AND NOT JSON_CONTAINS_PATH(archive, 'one', '$.goalsByYear');
