// The generated link is the static manifest. Keep it usable without JavaScript.
(async () => {
  const file = document.querySelector('#get a[download]');
  if (!file) return;
  const english = document.documentElement.lang === 'en';
  const shortcuts = document.querySelectorAll('[data-download]');
  const info = document.querySelector('.release-info');
  function unavailable() {
    for (const link of [file, ...shortcuts]) {
      link.removeAttribute('href');
      link.setAttribute('aria-disabled', 'true');
      link.textContent = english ? 'Currently unavailable' : 'فعلاً در دسترس نیست';
    }
    info.textContent = english ? 'Download not found. Please try again later.' : 'فایل دانلود پیدا نشد. کمی بعد دوباره تلاش کنید.';
  }
  if (!/^\/download\/MetroMax-\d+(?:\.\d+)*-[a-f0-9]{16}\.(apk|zip)$/.test(file.getAttribute('href'))) {
    return unavailable();
  }
  try {
    const response = await fetch(file.href, {method: 'HEAD', cache: 'no-store'});
    if ([404, 410].includes(response.status) || (response.ok &&
        (/text\/html/i.test(response.headers.get('content-type')) ||
         response.headers.get('content-length') === '0'))) return unavailable();
    if (!response.ok) return;
    for (const link of shortcuts) {
      link.href = file.href;
      link.download = '';
    }
  } catch {
    // A blocked HEAD request does not establish that GET is unavailable.
    info.append(english ? ' Could not verify download availability.' : ' امکان بررسی دسترسی به فایل نبود.');
  }
})();
