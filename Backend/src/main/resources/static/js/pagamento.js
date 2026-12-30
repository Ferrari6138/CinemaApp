document.addEventListener('DOMContentLoaded', function () {
    const tempo = document.getElementById('tempo');
    const fim = Date.now() + Number(tempo.dataset.segundos) * 1000;

    function atualizar() {
        const s = Math.max(0, Math.ceil((fim - Date.now()) / 1000));
        tempo.textContent = Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
        // o servidor decide: ao recarregar, uma reserva vencida volta para o mapa de assentos
        if (s === 0) { clearInterval(relogio); setTimeout(() => location.reload(), 1000); }
    }
    const relogio = setInterval(atualizar, 1000);
    atualizar();

    const campo = document.getElementById('codigo-pix');
    const botao = document.getElementById('copiar');
    botao.addEventListener('click', async function () {
        campo.select();
        try {
            await navigator.clipboard.writeText(campo.value);
            botao.textContent = 'Copiado';
        } catch (e) {
            botao.textContent = 'Selecionado'; // sem HTTPS o navegador não deixa copiar por script
        }
    });
});
