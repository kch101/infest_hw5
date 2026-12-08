'use strict';
(() => {
  const lab = document.querySelector('[data-lab]');
  if (!lab) return;
  const n = id => Number(document.getElementById(id).value);
  const fmt = value => new Intl.NumberFormat('ru-RU', {maximumFractionDigits: 2}).format(value);
  function update() {
    lab.querySelectorAll('input[type="range"]').forEach(input => {
      document.getElementById(input.id + '-val').textContent = fmt(Number(input.value));
    });
    let result;
    if (lab.dataset.lab === 'gdp') result = fmt(n('c') + n('i') + n('g') + n('nx'));
    if (lab.dataset.lab === 'inflation') {
      result = fmt((n('basket') / 1000 - 1) * 100) + '%';
      document.getElementById('real-income').textContent = 'Реальная зарплата: ' + fmt(((1 + n('wage') / 100) / (n('basket') / 1000) - 1) * 100) + '%';
    }
    if (lab.dataset.lab === 'crises') {
      const multiplier = 1 / (1 - n('mpc'));
      result = fmt(multiplier * n('spending'));
      document.getElementById('multiplier').textContent = 'Мультипликатор: ' + fmt(multiplier);
    }
    document.getElementById('result').textContent = result;
  }
  lab.addEventListener('input', update);
  update();
})();
