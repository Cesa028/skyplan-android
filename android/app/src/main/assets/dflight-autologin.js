(function () {
  if (window.__skAuto) return;
  window.__skAuto = 1;
  if (window.top !== window || !/(^|\.)d-flight\.it$/.test(location.hostname)) return;
  var U = __USER__, P = __PASS__;
  var KEY = 'skyplan_autologin_tries', LAST = 0;
  function tries() { return Number(sessionStorage.getItem(KEY) || 0); }
  function setVal(el, v) {
    var set = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
    el.focus(); set.call(el, v);
    ['input', 'change', 'blur'].forEach(function (t) { el.dispatchEvent(new Event(t, { bubbles: true })); });
  }
  // Compila e preme "Accedi". Se dopo il clic il modulo è ancora lì (pagina non pronta), riprova una volta sola.
  function submit(us, pw, round) {
    if (!us.value) setVal(us, U);
    if (!pw.value) setVal(pw, P);
    var n = 0, t = setInterval(function () {
      var b = document.getElementById('LoginButton');
      if (b && !b.disabled) {
        clearInterval(t); b.click();
        if (round < 2) setTimeout(function () {
          var us2 = document.querySelector('input[formcontrolname="username"]'), pw2 = document.getElementById('PasswordInput');
          if (us2 && pw2 && document.getElementById('LoginButton')) submit(us2, pw2, round + 1);
        }, 3500);
      } else if (++n > 160) clearInterval(t);
    }, 75);
  }
  function fill() {
    var us = document.querySelector('input[formcontrolname="username"]');
    var pw = document.getElementById('PasswordInput');
    if (!us || !pw) return false;
    if (tries() >= 1 || Date.now() - LAST < 120000) return true;
    LAST = Date.now(); sessionStorage.setItem(KEY, String(tries() + 1));
    setVal(us, U); setVal(pw, P);
    submit(us, pw, 1);
    return true;
  }
  setInterval(function () {
    if (fill()) return;
    var b = document.getElementById('userButton');
    if (b && !sessionStorage.getItem('skyplan_login_opened')) {
      sessionStorage.setItem('skyplan_login_opened', '1');
      setTimeout(function () { b.click(); }, 150);
    }
  }, 120);
})();
