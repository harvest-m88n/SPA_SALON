function getCookie(name) {
  const item = document.cookie.split('; ').find(value => value.startsWith(name + '='));
  return item ? decodeURIComponent(item.substring(name.length + 1)) : '';
}

async function getCsrfToken() {
  await fetch('/api/auth/csrf');
  return getCookie('XSRF-TOKEN');
}

function showMessage(text, success = false) {
  const message = document.getElementById('message');
  message.textContent = text;
  message.className = success ? 'message success' : 'message error';
}

const loginForm = document.getElementById('loginForm');
if (loginForm) {
  loginForm.addEventListener('submit', async event => {
    event.preventDefault();
    const token = await getCsrfToken();
    const body = new URLSearchParams(new FormData(loginForm));
    const response = await fetch('/login', {
      method: 'POST',
      headers: {'Content-Type': 'application/x-www-form-urlencoded', 'X-XSRF-TOKEN': token},
      body
    });
    if (response.status === 204) {
      location.href = '/app.html';
    } else {
      showMessage('Не удалось войти. Проверьте email и пароль.');
    }
  });
}

const registerForm = document.getElementById('registerForm');
if (registerForm) {
  registerForm.addEventListener('submit', async event => {
    event.preventDefault();
    const token = await getCsrfToken();
    const values = Object.fromEntries(new FormData(registerForm).entries());
    try {
      const response = await fetch('/api/auth/register', {
        method: 'POST',
        headers: {'Content-Type': 'application/json', 'X-XSRF-TOKEN': token},
        body: JSON.stringify(values)
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.message || 'Не удалось зарегистрироваться');
      showMessage('Регистрация завершена. Теперь можно войти.', true);
      registerForm.reset();
      setTimeout(() => location.href = '/login.html', 1200);
    } catch (error) {
      showMessage(error.message);
    }
  });
}
