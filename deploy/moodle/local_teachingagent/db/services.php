<?php
defined('MOODLE_INTERNAL') || die();

$functions = [
    'local_teachingagent_add_file_resource' => [
        'classname' => 'local_teachingagent\external\add_file_resource',
        'methodname' => 'execute',
        'description' => 'Add a file resource to a course from a draft file.',
        'type' => 'write',
        'ajax' => true,
        'capabilities' => 'moodle/course:manageactivities,mod/resource:addinstance',
    ],
    'local_teachingagent_publish_week_file' => [
        'classname' => 'local_teachingagent\external\publish_week_file',
        'methodname' => 'execute',
        'description' => 'Put a lesson file in a course section, replacing the file published before for the same lesson.',
        'type' => 'write',
        'ajax' => true,
        'capabilities' => 'moodle/course:manageactivities,mod/resource:addinstance',
    ],
    'local_teachingagent_name_sections' => [
        'classname' => 'local_teachingagent\external\name_sections',
        'methodname' => 'execute',
        'description' => 'Name the week sections of a course; sections that already have a name keep it.',
        'type' => 'write',
        'ajax' => true,
        'capabilities' => 'moodle/course:update',
    ],
];

$services = [
    'Teaching Agent' => [
        'functions' => [
            'core_course_create_courses',
            'core_course_get_courses_by_field',
            'local_teachingagent_add_file_resource',
            'local_teachingagent_publish_week_file',
            'local_teachingagent_name_sections',
        ],
        'restrictedusers' => 1,
        'enabled' => 1,
        'shortname' => 'teachingagent',
        'uploadfiles' => 1,
        'downloadfiles' => 0,
    ],
];
