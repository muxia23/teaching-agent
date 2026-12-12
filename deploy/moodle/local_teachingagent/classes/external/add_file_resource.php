<?php
namespace local_teachingagent\external;

use core_external\external_api;
use core_external\external_function_parameters;
use core_external\external_single_structure;
use core_external\external_value;

class add_file_resource extends external_api {
    public static function execute_parameters(): external_function_parameters {
        return new external_function_parameters([
            'courseid' => new external_value(PARAM_INT, 'Course id'),
            'name' => new external_value(PARAM_TEXT, 'Resource name'),
            'draftitemid' => new external_value(PARAM_INT, 'Draft file item id'),
        ]);
    }

    public static function execute(int $courseid, string $name, int $draftitemid): array {
        global $CFG, $DB;
        $params = self::validate_parameters(self::execute_parameters(), [
            'courseid' => $courseid,
            'name' => $name,
            'draftitemid' => $draftitemid,
        ]);

        require_once($CFG->dirroot . '/course/modlib.php');
        require_once($CFG->dirroot . '/mod/resource/lib.php');
        require_once($CFG->libdir . '/resourcelib.php');

        $course = get_course($params['courseid']);
        $context = \context_course::instance($course->id);
        self::validate_context($context);
        require_capability('moodle/course:manageactivities', $context);
        require_capability('mod/resource:addinstance', $context);

        $module = $DB->get_record('modules', ['name' => 'resource'], '*', MUST_EXIST);
        course_create_sections_if_missing($course, 1);

        $info = new \stdClass();
        $info->modulename = 'resource';
        $info->module = $module->id;
        $info->course = $course->id;
        $info->section = 1;
        $info->visible = 1;
        $info->visibleoncoursepage = 1;
        $info->name = trim($params['name']) === '' ? 'Lesson file' : trim($params['name']);
        $info->intro = '';
        $info->introformat = FORMAT_HTML;
        $info->introeditor = [
            'text' => '',
            'format' => FORMAT_HTML,
            'itemid' => 0,
        ];
        $info->files = $params['draftitemid'];
        $info->display = RESOURCELIB_DISPLAY_AUTO;
        $info->popupwidth = 620;
        $info->popupheight = 450;
        $info->printintro = 0;
        $info->showsize = 0;
        $info->showtype = 0;
        $info->showdate = 0;
        $info->filterfiles = 0;
        $info->revision = 1;

        $info = add_moduleinfo($info, $course, null);
        return [
            'cmid' => (int) $info->coursemodule,
            'name' => $info->name,
        ];
    }

    public static function execute_returns(): external_single_structure {
        return new external_single_structure([
            'cmid' => new external_value(PARAM_INT, 'Course module id'),
            'name' => new external_value(PARAM_TEXT, 'Resource name'),
        ]);
    }
}
