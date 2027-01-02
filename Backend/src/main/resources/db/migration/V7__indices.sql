-- O PostgreSQL não cria índice para chave estrangeira. Sem estes, abrir o mapa de uma sessão, os ingressos
-- de uma pessoa ou a página de um filme lê a tabela inteira.
create index ix_reservas_sessao on reservas (sessao_id);
create index ix_reservas_usuario on reservas (usuario_id);
create index ix_reservas_espera on reservas (status, expira_em);
create index ix_reservas_data on reservas (data_reserva);
create index ix_sessoes_filme on sessoes (filme_id);
create index ix_sessoes_sala on sessoes (cinema_id, sala, data_hora);
create index ix_sessoes_data on sessoes (data_hora);
