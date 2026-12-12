UPDATE users
SET name = 'Demo Teacher'
WHERE id = 'usr_1001' AND name = '张老师';

UPDATE fragments
SET location_label = CONCAT('PDF passage ', SUBSTRING(location_label, CHAR_LENGTH('PDF 段落 ') + 1))
WHERE location_label LIKE 'PDF 段落 %';

UPDATE fragments
SET location_label = CONCAT('DOCX passage ', SUBSTRING(location_label, CHAR_LENGTH('DOCX 段落 ') + 1))
WHERE location_label LIKE 'DOCX 段落 %';

UPDATE fragments
SET location_label = CONCAT('PPT block ', SUBSTRING(location_label, CHAR_LENGTH('PPT 区块 ') + 1))
WHERE location_label LIKE 'PPT 区块 %';

UPDATE fragments
SET location_label = CONCAT('OCR block ', SUBSTRING(location_label, CHAR_LENGTH('OCR 区块 ') + 1))
WHERE location_label LIKE 'OCR 区块 %';

UPDATE fragments
SET location_label = CONCAT('Audio passage ', SUBSTRING(location_label, CHAR_LENGTH('音频片段 ') + 1))
WHERE location_label LIKE '音频片段 %';

UPDATE fragments
SET location_label = CONCAT('Video passage ', SUBSTRING(location_label, CHAR_LENGTH('视频片段 ') + 1))
WHERE location_label LIKE '视频片段 %';
