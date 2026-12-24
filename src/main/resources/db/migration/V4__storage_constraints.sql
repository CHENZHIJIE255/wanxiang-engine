update memories set subject_ids = '' where subject_ids is null;
update memories set kind = 'event' where kind is null or trim(kind) = '';
update memories set keywords = '' where keywords is null;
alter table memories alter column subject_ids set not null;
alter table memories alter column kind set not null;
alter table memories alter column keywords set not null;
create unique index if not exists ux_actor_templates on actor_templates (actor_id, template_id);
create index if not exists idx_arc_status on arcs (status);
create index if not exists idx_thread_status on threads (status);
