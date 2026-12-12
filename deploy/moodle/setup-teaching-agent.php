<?php
define('CLI_SCRIPT', true);
require('/var/www/html/config.php');
require_once($CFG->libdir . '/clilib.php');
require_once($CFG->dirroot . '/user/lib.php');
require_once($CFG->dirroot . '/webservice/lib.php');

set_config('enablewebservices', 1);
set_config('webserviceprotocols', 'rest');
set_config('guestloginbutton', 0);
set_config('maxbytes', 64 * 1024 * 1024);

$service = $DB->get_record('external_services', ['shortname' => 'teachingagent']);
if (!$service) {
    $service = (object) [
        'name' => 'Teaching Agent',
        'shortname' => 'teachingagent',
        'enabled' => 1,
        'restrictedusers' => 1,
        'uploadfiles' => 1,
        'downloadfiles' => 0,
        'requiredcapability' => '',
        'timecreated' => time(),
        'timemodified' => time(),
    ];
    $service->id = $DB->insert_record('external_services', $service);
} else if (empty($service->uploadfiles) || empty($service->enabled)) {
    $service->uploadfiles = 1;
    $service->enabled = 1;
    $service->timemodified = time();
    $DB->update_record('external_services', $service);
}

$functions = [
    'core_course_create_courses',
    'core_course_get_courses_by_field',
    'local_teachingagent_add_file_resource',
    'local_teachingagent_publish_week_file',
];
foreach ($functions as $functionname) {
    if (!$DB->record_exists('external_functions', ['name' => $functionname])) {
        cli_error("Missing web service function {$functionname}");
    }
    if (!$DB->record_exists('external_services_functions', [
        'externalserviceid' => $service->id,
        'functionname' => $functionname,
    ])) {
        $DB->insert_record('external_services_functions', (object) [
            'externalserviceid' => $service->id,
            'functionname' => $functionname,
        ]);
    }
}

$username = 'teachingagent';
$user = $DB->get_record('user', ['username' => $username, 'mnethostid' => $CFG->mnet_localhost_id]);
if (!$user) {
    $user = (object) [
        'username' => $username,
        'auth' => 'manual',
        'confirmed' => 1,
        'mnethostid' => $CFG->mnet_localhost_id,
        'password' => hash_internal_user_password(bin2hex(random_bytes(18))),
        'firstname' => 'Teaching',
        'lastname' => 'Agent',
        'email' => 'teachingagent@example.invalid',
    ];
    $user->id = user_create_user($user, false, false);
}

$systemcontext = context_system::instance();
$manager = $DB->get_record('role', ['shortname' => 'manager'], '*', MUST_EXIST);
role_assign($manager->id, $user->id, $systemcontext->id);

// Managers cannot use REST by default; a small role gives only that to this user.
$wsrole = $DB->get_record('role', ['shortname' => 'teachingagentws']);
$wsroleid = $wsrole ? $wsrole->id : create_role('Teaching Agent web service', 'teachingagentws',
    'Lets the Teaching Agent backend call Moodle web services over REST.');
set_role_contextlevels($wsroleid, [CONTEXT_SYSTEM]);
assign_capability('webservice/rest:use', CAP_ALLOW, $wsroleid, $systemcontext->id, true);
role_assign($wsroleid, $user->id, $systemcontext->id);

if (!$DB->record_exists('external_services_users', [
    'externalserviceid' => $service->id,
    'userid' => $user->id,
])) {
    $DB->insert_record('external_services_users', (object) [
        'externalserviceid' => $service->id,
        'userid' => $user->id,
        'iprestriction' => '',
        'validuntil' => 0,
        'timecreated' => time(),
    ]);
}

$existing = $DB->get_record('external_tokens', [
    'userid' => $user->id,
    'externalserviceid' => $service->id,
    'tokentype' => EXTERNAL_TOKEN_PERMANENT,
]);
if ($existing) {
    $tokenvalue = $existing->token;
} else {
    // Moodle 4.2 moved token creation to \core_external\util; the old function is gone in 5.x.
    $tokenvalue = class_exists('\core_external\util')
        ? \core_external\util::generate_token(EXTERNAL_TOKEN_PERMANENT, $service, $user->id, $systemcontext, 0, '')
        : external_generate_token(EXTERNAL_TOKEN_PERMANENT, $service, $user->id, $systemcontext, 0, '');
}

$tokenpath = '/var/moodle-secrets/token';
if (file_put_contents($tokenpath, $tokenvalue) === false) {
    cli_error('Could not write the token file');
}
chmod($tokenpath, 0600);
echo "TOKEN_READY\n";
