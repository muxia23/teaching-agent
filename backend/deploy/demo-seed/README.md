# Demo Project Seed

This directory stores the seed SQL for the retained demo project:

- Project ID: `proj_fa71a90137ba`
- Project name: `Properties and Insertion Rebalancing of Red-Black Trees`
- Includes: project metadata, material record, parse job, generation jobs, generation sources, and artifacts.

After a fresh deployment has started and Flyway migrations have completed, restore the demo data with:

```bash
backend/scripts/restore-demo-project-seed.sh
```

To refresh the seed from the current Docker database:

```bash
backend/scripts/export-demo-project-seed.sh
```

The scripts default to the repository-level `docker-compose.yml` and MySQL service `mysql`. Override `COMPOSE_FILE`, `MYSQL_SERVICE`, `DB_NAME`, `MYSQL_ROOT_USER`, `MYSQL_ROOT_PASSWORD`, `PROJECT_ID`, or `SEED_FILE` if a deployment uses different names.
