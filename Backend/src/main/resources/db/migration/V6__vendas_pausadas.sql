-- Separa a sessão que a administração pausou da que o gestor automático tirou da programação.
alter table sessoes add column pausada boolean not null default false;
