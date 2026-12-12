-- Demo seed for Teaching Agent project proj_fa71a90137ba
-- Exported from the current database. Re-import after Flyway migrations finish.
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS=0;

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `projects`
--
-- WHERE:  id='proj_fa71a90137ba'

LOCK TABLES `projects` WRITE;
/*!40000 ALTER TABLE `projects` DISABLE KEYS */;
REPLACE INTO `projects` VALUES ('proj_fa71a90137ba','红黑树的性质与插入调整','数据结构','大学二年级',NULL,'红黑树的性质与插入调整','面向大学数据结构课程，讲清红黑树的核心性质、旋转与染色逻辑，并生成带算法示意、板书节奏和课堂练习的课件与教案。\n授课时长：90 分钟','DRAFT','','usr_1001',1,0,0,1,4,5,0,'2026-04-22 03:04:20','2026-04-22 12:50:51',0,'PRIVATE',NULL);
/*!40000 ALTER TABLE `projects` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:09

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `materials`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `materials` WRITE;
/*!40000 ALTER TABLE `materials` DISABLE KEYS */;
REPLACE INTO `materials` VALUES ('mat_086a331f0998','proj_fa71a90137ba','红黑树课件','01_Black_Red_Trees.pdf','PDF','application/pdf',452506,'zh-CN','FAILED','UPLOADED','oss://teaching-agent-1/projects/proj_fa71a90137ba/materials/mat_086a331f0998/01_Black_Red_Trees.pdf',NULL,'','红黑树相关课件','pj_f4079ca8e315',NULL,'F577C67BA07F5FB2B1926AFDBDD5A5CF',NULL,NULL,NULL,'zh-CN','2026-04-22 12:50:34','2026-04-22 12:50:51',0,'usr_1001','PDF','01_Black_Red_Trees.pdf','oss','projects/proj_fa71a90137ba/materials/mat_086a331f0998/01_Black_Red_Trees.pdf');
/*!40000 ALTER TABLE `materials` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:09

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `material_upload_records`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `material_upload_records` WRITE;
/*!40000 ALTER TABLE `material_upload_records` DISABLE KEYS */;
REPLACE INTO `material_upload_records` VALUES ('ulr_9b67b4d207b1','mat_086a331f0998','proj_fa71a90137ba','01_Black_Red_Trees.pdf','application/pdf',452506,'UPLOADED',NULL,'2026-04-22 12:50:34','2026-04-22 12:50:34');
/*!40000 ALTER TABLE `material_upload_records` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `parse_jobs`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `parse_jobs` WRITE;
/*!40000 ALTER TABLE `parse_jobs` DISABLE KEYS */;
REPLACE INTO `parse_jobs` VALUES ('pj_f4079ca8e315','proj_fa71a90137ba','mat_086a331f0998','AUTO','FAILED',100,'FAILED','2026-04-22 12:50:40','2026-04-22 12:50:40','2026-04-22 12:50:51','mark/reset not supported',1,0,1,0,0,'mat_086a331f0998','MATERIAL_PARSE','usr_1001','router-empty:poi=0,ocr=0,scannedPdf=0,tika=1,video=0','2026-04-22 12:50:51');
/*!40000 ALTER TABLE `parse_jobs` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `fragments`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `fragments` WRITE;
/*!40000 ALTER TABLE `fragments` DISABLE KEYS */;
/*!40000 ALTER TABLE `fragments` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `generation_jobs`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `generation_jobs` WRITE;
/*!40000 ALTER TABLE `generation_jobs` DISABLE KEYS */;
REPLACE INTO `generation_jobs` VALUES ('gj_a891a8cb30dd','proj_fa71a90137ba','红黑树的性质与插入调整教案生成任务','LESSON_PLAN','SUCCEEDED',100,2,'{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]}','{\"mode\":\"UPLOAD\"}','{\"themeName\":\"stage2\",\"includeExercises\":true,\"includeInteractiveResources\":true,\"includeAnimations\":false}',NULL,'2026-04-22 03:04:29','2026-04-22 03:04:31','2026-04-22 03:04:38','LESSON_PLAN','{\"title\":\"红黑树的性质与插入调整教案生成任务\",\"outputType\":\"LESSON_PLAN\",\"contentProfile\":{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]},\"sourceSelection\":{\"mode\":\"UPLOAD\"},\"selectionSummary\":{\"materialIds\":[],\"fragmentIds\":[],\"transcriptionSessionIds\":[],\"transcriptSegmentIds\":[],\"includeTranscript\":false,\"includeReferenceMaterial\":false,\"keywordRecallUsed\":false,\"materialCount\":0,\"fragmentCount\":0,\"transcriptCount\":0,\"totalSourceCount\":0,\"warnings\":[],\"resolutionMode\":\"UPLOAD\"},\"renderOptions\":{\"themeName\":\"stage2\",\"includeExercises\":true,\"includeInteractiveResources\":true,\"includeAnimations\":false}}','rendered lesson plan artifacts from source gsrc_b668605ca4f9','usr_1001','2026-04-22 03:04:38'),('gj_c3ecdff5c6cf','proj_fa71a90137ba','红黑树的性质与插入调整动画生成任务','ANIMATION','SUCCEEDED',100,1,'{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]}','{\"mode\":\"UPLOAD\"}','{\"themeName\":\"stage2\",\"includeExercises\":false,\"includeInteractiveResources\":false,\"includeAnimations\":false}',NULL,'2026-04-22 03:06:37','2026-04-22 03:06:39','2026-04-22 03:06:43','ANIMATION','{\"title\":\"红黑树的性质与插入调整动画生成任务\",\"outputType\":\"ANIMATION\",\"contentProfile\":{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]},\"sourceSelection\":{\"mode\":\"UPLOAD\"},\"selectionSummary\":{\"materialIds\":[],\"fragmentIds\":[],\"transcriptionSessionIds\":[],\"transcriptSegmentIds\":[],\"includeTranscript\":false,\"includeReferenceMaterial\":false,\"keywordRecallUsed\":false,\"materialCount\":0,\"fragmentCount\":0,\"transcriptCount\":0,\"totalSourceCount\":0,\"warnings\":[],\"resolutionMode\":\"UPLOAD\"},\"renderOptions\":{\"themeName\":\"stage2\",\"includeExercises\":false,\"includeInteractiveResources\":false,\"includeAnimations\":false}}','returned prebuilt animation html from source gsrc_58eefefa89ba','usr_1001','2026-04-22 03:06:43'),('gj_c6a201b99c5c','proj_fa71a90137ba','红黑树的性质与插入调整小游戏生成任务','GAME','SUCCEEDED',100,1,'{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]}','{\"mode\":\"UPLOAD\"}','{\"themeName\":\"stage2\",\"includeExercises\":false,\"includeInteractiveResources\":false,\"includeAnimations\":false}',NULL,'2026-04-22 03:05:48','2026-04-22 03:05:51','2026-04-22 03:05:55','GAME','{\"title\":\"红黑树的性质与插入调整小游戏生成任务\",\"outputType\":\"GAME\",\"contentProfile\":{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]},\"sourceSelection\":{\"mode\":\"UPLOAD\"},\"selectionSummary\":{\"materialIds\":[],\"fragmentIds\":[],\"transcriptionSessionIds\":[],\"transcriptSegmentIds\":[],\"includeTranscript\":false,\"includeReferenceMaterial\":false,\"keywordRecallUsed\":false,\"materialCount\":0,\"fragmentCount\":0,\"transcriptCount\":0,\"totalSourceCount\":0,\"warnings\":[],\"resolutionMode\":\"UPLOAD\"},\"renderOptions\":{\"themeName\":\"stage2\",\"includeExercises\":false,\"includeInteractiveResources\":false,\"includeAnimations\":false}}','returned prebuilt interactive game html from source gsrc_07a55cb77849','usr_1001','2026-04-22 03:05:55'),('gj_debdfc6cfdbc','proj_fa71a90137ba','红黑树的性质与插入调整课件生成任务','COURSEWARE','SUCCEEDED',100,1,'{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]}','{\"mode\":\"UPLOAD\"}','{\"themeName\":\"stage2\",\"pageCount\":12,\"includeExercises\":false,\"includeInteractiveResources\":false,\"includeAnimations\":false}',NULL,'2026-04-22 03:05:16','2026-04-22 03:05:20','2026-04-22 03:05:23','SLIDE_DECK','{\"title\":\"红黑树的性质与插入调整课件生成任务\",\"outputType\":\"COURSEWARE\",\"contentProfile\":{\"lessonTitle\":\"红黑树的性质与插入调整\",\"subject\":\"数据结构\",\"chapterTitle\":\"红黑树的性质与插入调整\",\"gradeLevel\":\"大学二年级\",\"durationMinutes\":45,\"language\":\"zh-CN\",\"teachingObjectives\":[\"面向大学数据结构课程\",\"讲清红黑树的核心性质、旋转与染色逻辑\",\"并生成带算法示意、板书节奏和课堂练习的课件与教案。\"],\"keyPoints\":[\"授课时长：90 分钟\"]},\"sourceSelection\":{\"mode\":\"UPLOAD\"},\"selectionSummary\":{\"materialIds\":[],\"fragmentIds\":[],\"transcriptionSessionIds\":[],\"transcriptSegmentIds\":[],\"includeTranscript\":false,\"includeReferenceMaterial\":false,\"keywordRecallUsed\":false,\"materialCount\":0,\"fragmentCount\":0,\"transcriptCount\":0,\"totalSourceCount\":0,\"warnings\":[],\"resolutionMode\":\"UPLOAD\"},\"renderOptions\":{\"themeName\":\"stage2\",\"pageCount\":12,\"includeExercises\":false,\"includeInteractiveResources\":false,\"includeAnimations\":false}}','default-artifact-delivered:COURSEWARE_PPTX','usr_1001','2026-04-22 03:05:23');
/*!40000 ALTER TABLE `generation_jobs` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `generation_sources`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `generation_sources` WRITE;
/*!40000 ALTER TABLE `generation_sources` DISABLE KEYS */;
REPLACE INTO `generation_sources` VALUES ('gsrc_07a55cb77849','proj_fa71a90137ba','gj_c6a201b99c5c','GAME_HTML','game.html','text/html',60445,1,'66365431A925EC8A0023E733B37AE3CB','oss','projects/proj_fa71a90137ba/generation-jobs/gj_c6a201b99c5c/sources/gsrc_07a55cb77849/v1/game.html','oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_c6a201b99c5c/sources/gsrc_07a55cb77849/v1/game.html','PROCESSED','系统候补源文件：红黑树小游戏','usr_1001','2026-04-22 03:05:51','2026-04-22 03:05:55'),('gsrc_3c1cc66df008','proj_fa71a90137ba','gj_debdfc6cfdbc','COURSEWARE_MARKDOWN','Red-Black Tree.pptx','text/markdown',2308550,1,'0160C95EBAE7CF4433653DBAE3FEB880','oss','projects/proj_fa71a90137ba/generation-jobs/gj_debdfc6cfdbc/sources/gsrc_3c1cc66df008/v1/Red-Black_Tree.pptx','oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_debdfc6cfdbc/sources/gsrc_3c1cc66df008/v1/Red-Black_Tree.pptx','PROCESSED','系统候补源文件：红黑树课件','usr_1001','2026-04-22 03:05:20','2026-04-22 03:05:23'),('gsrc_58eefefa89ba','proj_fa71a90137ba','gj_c3ecdff5c6cf','ANIMATION_HTML','animation.html','text/html',36900,1,'7303B4AB10D54CE1EE672FFEB76B82AA','oss','projects/proj_fa71a90137ba/generation-jobs/gj_c3ecdff5c6cf/sources/gsrc_58eefefa89ba/v1/animation.html','oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_c3ecdff5c6cf/sources/gsrc_58eefefa89ba/v1/animation.html','PROCESSED','系统候补源文件：红黑树动画','usr_1001','2026-04-22 03:06:39','2026-04-22 03:06:43'),('gsrc_b668605ca4f9','proj_fa71a90137ba','gj_a891a8cb30dd','LESSON_PLAN_HTML','lesson-plan.html','text/html',28838,1,'25AFB9337E52BA0544F44871726068B3','oss','projects/proj_fa71a90137ba/generation-jobs/gj_a891a8cb30dd/sources/gsrc_b668605ca4f9/v1/lesson-plan.html','oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_a891a8cb30dd/sources/gsrc_b668605ca4f9/v1/lesson-plan.html','PROCESSED','系统候补源文件：红黑树教案','usr_1001','2026-04-22 03:04:31','2026-04-22 03:04:38');
/*!40000 ALTER TABLE `generation_sources` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `generation_job_fragments`
--
-- WHERE:  generation_job_id IN (SELECT id FROM generation_jobs WHERE project_id='proj_fa71a90137ba')

LOCK TABLES `generation_job_fragments` WRITE;
/*!40000 ALTER TABLE `generation_job_fragments` DISABLE KEYS */;
/*!40000 ALTER TABLE `generation_job_fragments` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `artifacts`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `artifacts` WRITE;
/*!40000 ALTER TABLE `artifacts` DISABLE KEYS */;
REPLACE INTO `artifacts` VALUES ('art_143dd0c1d663','proj_fa71a90137ba','gj_c3ecdff5c6cf','ANIMATION_HTML','红黑树的性质与插入调整动画.html','text/html; charset=UTF-8',36900,1,'7303B4AB10D54CE1EE672FFEB76B82AA',1,'oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_c3ecdff5c6cf/artifacts/art_143dd0c1d663/_____________.html','READY','2026-04-22 03:06:41','oss','2026-04-22 03:06:41','projects/proj_fa71a90137ba/generation-jobs/gj_c3ecdff5c6cf/artifacts/art_143dd0c1d663/_____________.html'),('art_4a3a66e38d05','proj_fa71a90137ba','gj_debdfc6cfdbc','COURSEWARE_PPTX','红黑树的性质与插入调整演示文稿.pptx','application/vnd.openxmlformats-officedocument.presentationml.presentation',2749925,1,'FDA5A06214992F0B0F87963C15193676',0,'oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_debdfc6cfdbc/artifacts/art_4a3a66e38d05/_______________.pptx','READY','2026-04-22 03:05:20','oss','2026-04-22 03:05:20','projects/proj_fa71a90137ba/generation-jobs/gj_debdfc6cfdbc/artifacts/art_4a3a66e38d05/_______________.pptx'),('art_6379087fb294','proj_fa71a90137ba','gj_a891a8cb30dd','LESSON_PLAN_DOCX','红黑树的性质与插入调整教案.docx','application/vnd.openxmlformats-officedocument.wordprocessingml.document',24209,1,'DECC1BDCBFD24E9FE5E8D080C0DFAD36',0,'oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_a891a8cb30dd/artifacts/art_6379087fb294/_____________.docx','READY','2026-04-22 03:04:34','oss','2026-04-22 03:04:34','projects/proj_fa71a90137ba/generation-jobs/gj_a891a8cb30dd/artifacts/art_6379087fb294/_____________.docx'),('art_d8bc67db672e','proj_fa71a90137ba','gj_a891a8cb30dd','LESSON_PLAN_HTML','红黑树的性质与插入调整教案.html','text/html; charset=UTF-8',51046,1,'36AFF3E6AFBE1D37F08A6C25148854B7',1,'oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_a891a8cb30dd/artifacts/art_d8bc67db672e/_____________.html','READY','2026-04-22 03:04:36','oss','2026-04-22 03:04:36','projects/proj_fa71a90137ba/generation-jobs/gj_a891a8cb30dd/artifacts/art_d8bc67db672e/_____________.html'),('art_df948677e705','proj_fa71a90137ba','gj_c6a201b99c5c','GAME_HTML','红黑树的性质与插入调整小游戏.html','text/html; charset=UTF-8',60445,1,'66365431A925EC8A0023E733B37AE3CB',1,'oss://teaching-agent-1/projects/proj_fa71a90137ba/generation-jobs/gj_c6a201b99c5c/artifacts/art_df948677e705/______________.html','READY','2026-04-22 03:05:53','oss','2026-04-22 03:05:53','projects/proj_fa71a90137ba/generation-jobs/gj_c6a201b99c5c/artifacts/art_df948677e705/______________.html');
/*!40000 ALTER TABLE `artifacts` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `interactive_resources`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `interactive_resources` WRITE;
/*!40000 ALTER TABLE `interactive_resources` DISABLE KEYS */;
/*!40000 ALTER TABLE `interactive_resources` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `interactive_resource_files`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `interactive_resource_files` WRITE;
/*!40000 ALTER TABLE `interactive_resource_files` DISABLE KEYS */;
/*!40000 ALTER TABLE `interactive_resource_files` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `transcription_sessions`
--
-- WHERE:  project_id='proj_fa71a90137ba'

LOCK TABLES `transcription_sessions` WRITE;
/*!40000 ALTER TABLE `transcription_sessions` DISABLE KEYS */;
/*!40000 ALTER TABLE `transcription_sessions` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:10

-- MySQL dump 10.13  Distrib 8.4.9, for Linux (aarch64)
--
-- Host: localhost    Database: teachingagent
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Dumping data for table `transcript_segments`
--
-- WHERE:  session_id IN (SELECT id FROM transcription_sessions WHERE project_id='proj_fa71a90137ba')

LOCK TABLES `transcript_segments` WRITE;
/*!40000 ALTER TABLE `transcript_segments` DISABLE KEYS */;
/*!40000 ALTER TABLE `transcript_segments` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-04-28 10:52:11

SET FOREIGN_KEY_CHECKS=1;
