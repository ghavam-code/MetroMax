// Keep links visible when the browser cannot run the filter.
const finder = document.querySelector('.finder');
const cityCards = [...document.querySelectorAll('[data-city]')];
const search = finder.querySelector('input');
const normalizeCity = value => value.toLowerCase().replace(/ي/g, 'ی').replace(/ك/g, 'ک').replace(/[\s\u200c]/g, '');
function filterCities() {
  const query = normalizeCity(search.value);
  for (const link of cityCards) link.hidden = !normalizeCity(link.dataset.city).includes(query);
  finder.querySelector('[role=status]').textContent = cityCards.every(link => link.hidden)
    ? document.documentElement.lang === 'en' ? 'No cities found. Try a shorter name.' : 'شهری پیدا نشد. نام کوتاه‌تری بنویسید.' : '';
}
search.addEventListener('input', filterCities);
finder.hidden = false;
filterCities();
