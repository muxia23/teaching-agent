# Moodle plugin: local_teachingagent

Teaching Agent publishes slides to Moodle through this plugin. A semester course becomes one Moodle
course, each week goes into its own section ("Week 9 · Hash tables"), and publishing a week again
replaces that week's file instead of adding a copy. A lesson outside a semester course gets a Moodle
course of its own, with the file in section 1.

Web service functions (service "Teaching Agent", shortname `teachingagent`):

| Function | Use |
|---|---|
| `core_course_get_courses_by_field` / `core_course_create_courses` | find or create the course |
| `local_teachingagent_publish_week_file` (1.1) | put the file in the week's section, replace on republish |
| `local_teachingagent_name_sections` (1.2) | name every week's section ("Week 3 · Recursion"); a section already named keeps its name |
| `local_teachingagent_add_file_resource` (1.0) | old call, kept for older backends |

## Update an existing site (needs shell access to the Moodle server)

The web plugin installer cannot write to the plugin folder on our site, so the update is a file copy.

1. Copy this folder to the Moodle code as `local/teachingagent`. On Moodle 5.1 and later the code lives
   under `public/`:

   ```bash
   # from the repo root, on the Moodle server (adjust the Moodle path)
   rsync -a --delete deploy/moodle/local_teachingagent/ /var/www/html/public/local/teachingagent/
   ```

   If Moodle runs in Docker, copy into the folder that is mounted at that path.
2. Log in as a site administrator and open **Site administration → Notifications**. Moodle shows
   "Teaching Agent 1.2" as an upgrade; click **Upgrade Moodle database now**. Or run
   `php admin/cli/upgrade.php --non-interactive` inside the Moodle container.
3. Check **Site administration → Server → Web services → External services → Teaching Agent →
   Functions** lists `local_teachingagent_publish_week_file` and `local_teachingagent_name_sections`.

A backend that calls `local_teachingagent_name_sections` still publishes to a site on 1.1; the week
sections there just keep Moodle's default name ("New section") until the site is updated.

## Connect the backend

Create a token for the "Teaching Agent" service (**Site administration → Server → Web services →
Manage tokens**) for a user with course-creation rights, and set on the backend:

```bash
MOODLE_BASE_URL=https://your-moodle.example.com
MOODLE_PUBLIC_URL=https://your-moodle.example.com
MOODLE_TOKEN=<token>
```

Locally, put these three lines in `config/moodle-secrets.env` (gitignored); `start-local-real.sh`
loads it.

## New self-hosted site

`compose.yml`, `bootstrap.sh` and `setup-teaching-agent.php` set up a Moodle in Docker with web
services, the service, a `teachingagent` user and a token.
