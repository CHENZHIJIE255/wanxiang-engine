create index if not exists idx_ea_event on event_actors (event_id);
create index if not exists idx_tb_owner_field on text_blocks (owner_id, field);
create index if not exists idx_ok_org_clearance on org_knowledge (org_id, min_clearance);
