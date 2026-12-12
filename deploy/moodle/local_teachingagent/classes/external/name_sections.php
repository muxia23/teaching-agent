<?php
namespace local_teachingagent\external;

use core_external\external_api;
use core_external\external_function_parameters;
use core_external\external_multiple_structure;
use core_external\external_single_structure;
use core_external\external_value;

/**
 * Names a course's week sections, creating any that are missing. A section that already has a name keeps it,
 * so a name the teacher changed in Moodle is never overwritten.
 */
class name_sections extends external_api {
    public static function execute_parameters(): external_function_parameters {
        return new external_function_parameters([
            'courseid' => new external_value(PARAM_INT, 'Course id'),
            'sections' => new external_multiple_structure(new external_single_structure([
                'section' => new external_value(PARAM_INT, 'Section number, for example the week'),
                'name' => new external_value(PARAM_TEXT, 'Section name'),
            ])),
        ]);
    }

    public static function execute(int $courseid, array $sections): array {
        global $CFG, $DB;
        $params = self::validate_parameters(self::execute_parameters(), [
            'courseid' => $courseid,
            'sections' => $sections,
        ]);
        require_once($CFG->dirroot . '/course/lib.php');

        $course = get_course($params['courseid']);
        $context = \context_course::instance($course->id);
        self::validate_context($context);
        require_capability('moodle/course:update', $context);

        $names = [];
        foreach ($params['sections'] as $item) {
            $number = (int) $item['section'];
            $name = trim($item['name']);
            if ($number > 0 && $name !== '') {
                $names[$number] = $name;
            }
        }
        if (!$names) {
            return ['renamed' => 0];
        }

        // Sections are numbered without gaps.
        $numbers = range(1, max(array_keys($names)));
        $formatactions = class_exists('\core_courseformat\formatactions');
        if ($formatactions) {
            \core_courseformat\formatactions::section($course)->create_if_missing($numbers);
        } else {
            course_create_sections_if_missing($course, $numbers);
        }

        $renamed = 0;
        foreach ($names as $number => $name) {
            $record = $DB->get_record('course_sections', ['course' => $course->id, 'section' => $number], '*', MUST_EXIST);
            if ((string) $record->name !== '') {
                continue;
            }
            if ($formatactions) {
                $info = get_fast_modinfo($course)->get_section_info($number, MUST_EXIST);
                \core_courseformat\formatactions::section($course)->update($info, ['name' => $name]);
            } else {
                course_update_section($course, $record, ['name' => $name]);
            }
            $renamed++;
        }
        return ['renamed' => $renamed];
    }

    public static function execute_returns(): external_single_structure {
        return new external_single_structure([
            'renamed' => new external_value(PARAM_INT, 'How many sections got a name'),
        ]);
    }
}
