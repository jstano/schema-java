--liquibase formatted sql

--changeset test:post-create
insert into seeded (id) select id from seed_source;
