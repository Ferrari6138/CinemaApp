-- Áudio de cada sessão: DUBLADO, LEGENDADO ou ORIGINAL. As sessões já criadas ficam sem
-- informação até alguém da administração preencher, para o site não afirmar o que não sabe.
alter table sessoes add column audio varchar(20);

-- Idioma original do filme ("pt", "en"), vindo do TMDB: filme brasileiro não passa legendado.
alter table filmes add column idioma_original varchar(10);
