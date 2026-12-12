<?php
namespace local_teachingagent\external;

use core_external\external_api;
use core_external\external_function_parameters;
use core_external\external_single_structure;
use core_external\external_value;

/**
 * Puts one lesson file in a course section. The file is found again by its course-module idnumber, so
 * publishing the same lesson again replaces the file instead of adding a second copy.
 */
class publish_week_file extends external_api {
    public static function execute_parameters(): external_function_parameters {
        return new external_function_parameters([
            'courseid' => new external_value(PARAM_INT, 'Course id'),
            'section' => new external_value(PARAM_INT, 'Section number, for example the week'),
            'sectionname' => new external_value(PARAM_TEXT, 'Section name; empty keeps the current name', VALUE_DEFAULT, ''),
            'name' => new external_value(PARAM_TEXT, 'Resource name'),
            'idnumber' => new external_value(PARAM_RAW, 'Key that identifies this lesson file in the course'),
            'draftitemid' => new external_value(PARAM_INT, 'Draft file item id'),
        ]);
    }

    public static function execute(int $courseid, int $section, string $sectionname, string $name, string $idnumber,
                                   int $draftitemid): array {
        global $CFG, $DB;
        $params = self::validate_parameters(self::execute_parameters(), [
            'courseid' => $courseid,
            'section' => $section,
            'sectionname' => $sectionname,
            'name' => $name,
            'idnumber' => $idnumber,
            'draftitemid' => $draftitemid,
        ]);

        require_once($CFG->dirroot . '/course/lib.php');
        require_once($CFG->dirroot . '/course/modlib.php');
        require_once($CFG->dirroot . '/mod/resource/lib.php');
        require_once($CFG->dirroot . '/mod/resource/locallib.php');
        require_once($CFG->libdir . '/resourcelib.php');

        $course = get_course($params['courseid']);
        $context = \context_course::instance($course->id);
        self::validate_context($context);
        require_capability('moodle/course:manageactivities', $context);
        require_capability('mod/resource:addinstance', $context);

        $sectionnum = max(0, $params['section']);
        $idnumber = trim($params['idnumber']);
        if ($idnumber === '') {
            throw new \invalid_parameter_exception('idnumber is required');
        }
        $title = trim($params['name']) === '' ? 'Lesson file' : trim($params['name']);

        self::ensure_section($course, $sectionnum, trim($params['sectionname']));

        $existing = $DB->get_record_sql(
            "SELECT cm.id, cm.instance
               FROM {course_modules} cm
               JOIN {modules} m ON m.id = cm.module AND m.name = 'resource'
              WHERE cm.course = :course AND cm.idnumber = :idnumber AND cm.deletioninprogress = 0",
            ['course' => $course->id, 'idnumber' => $idnumber],
            IGNORE_MULTIPLE
        );

        if ($existing) {
            $resource = $DB->get_record('resource', ['id' => $existing->instance], '*', MUST_EXIST);
            resource_set_mainfile((object) [
                'coursemodule' => $existing->id,
                'files' => $params['draftitemid'],
                'display' => $resource->display,
            ]);
            $resource->name = $title;
            $resource->revision = (int) $resource->revision + 1;
            $resource->timemodified = time();
            $DB->update_record('resource', $resource);
            rebuild_course_cache($course->id, true);
            return ['cmid' => (int) $existing->id, 'name' => $title, 'replaced' => true];
        }

        $module = $DB->get_record('modules', ['name' => 'resource'], '*', MUST_EXIST);
        $info = new \stdClass();
        $info->modulename = 'resource';
        $info->module = $module->id;
        $info->course = $course->id;
        $info->section = $sectionnum;
        $info->visible = 1;
        $info->visibleoncoursepage = 1;
        $info->cmidnumber = $idnumber;
        $info->name = $title;
        $info->intro = '';
        $info->introformat = FORMAT_HTML;
        $info->introeditor = ['text' => '', 'format' => FORMAT_HTML, 'itemid' => 0];
        $info->files = $params['draftitemid'];
        $info->display = RESOURCELIB_DISPLAY_AUTO;
        $info->popupwidth = 620;
        $info->popupheight = 450;
        $info->printintro = 0;
        $info->showsize = 1;
        $info->showtype = 1;
        $info->showdate = 0;
        $info->filterfiles = 0;
        $info->revision = 1;
        $info = add_moduleinfo($info, $course, null);
        return ['cmid' => (int) $info->coursemodule, 'name' => $info->name, 'replaced' => false];
    }

    private static function ensure_section(\stdClass $course, int $sectionnum, string $sectionname): void {
        global $DB;
        // Sections are numbered without gaps, so week 9 also needs weeks 1 to 8.
        $numbers = $sectionnum > 0 ? range(1, $sectionnum) : [0];
        if (class_exists('\core_courseformat\formatactions')) {
            \core_courseformat\formatactions::section($course)->create_if_missing($numbers);
        } else {
            course_create_sections_if_missing($course, $numbers);
        }
        if ($sectionname === '' || $sectionnum === 0) {
            return;
        }
        $record = $DB->get_record('course_sections', ['course' => $course->id, 'section' => $sectionnum], '*', MUST_EXIST);
        if ((string) $record->name === $sectionname) {
            return;
        }
        if (class_exists('\core_courseformat\formatactions')) {
            $info = get_fast_modinfo($course)->get_section_info($sectionnum, MUST_EXIST);
            \core_courseformat\formatactions::section($course)->update($info, ['name' => $sectionname]);
        } else {
            course_update_section($course, $record, ['name' => $sectionname]);
        }
    }

    public static function execute_returns(): external_single_structure {
        return new external_single_structure([
            'cmid' => new external_value(PARAM_INT, 'Course module id'),
            'name' => new external_value(PARAM_TEXT, 'Resource name'),
            'replaced' => new external_value(PARAM_BOOL, 'True when an earlier file was replaced'),
        ]);
    }
}
