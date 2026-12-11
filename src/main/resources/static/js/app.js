let currentUser;
let services = [];

function cookie(name) {
  const item = document.cookie.split('; ').find(value => value.startsWith(name + '='));
  return item ? decodeURIComponent(item.substring(name.length + 1)) : '';
}

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, character => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[character]));
}

function notify(message, error = false) {
  const box = document.getElementById('notice');
  box.textContent = message;
  box.className = error ? 'notice error visible' : 'notice visible';
  window.clearTimeout(notify.timer);
  notify.timer = window.setTimeout(() => box.classList.remove('visible'), 4500);
}

async function api(url, options = {}) {
  const method = (options.method || 'GET').toUpperCase();
  const headers = {...(options.headers || {})};
  if (options.body && typeof options.body !== 'string') {
    headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(options.body);
  }
  if (method !== 'GET' && method !== 'HEAD') headers['X-XSRF-TOKEN'] = cookie('XSRF-TOKEN');
  const response = await fetch(url, {...options, method, headers});
  if (response.status === 401) {
    location.href = '/login.html';
    throw new Error('Требуется авторизация');
  }
  if (response.status === 204) return null;
  const text = await response.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = {message: 'Сервер вернул неожиданный ответ'};
  }
  if (!response.ok) throw new Error(data?.message || 'Не удалось выполнить запрос');
  return data;
}

function isAdmin() {
  return currentUser?.role === 'ADMIN';
}

function isClient() {
  return currentUser?.role === 'CLIENT';
}

function isMaster() {
  return currentUser?.role === 'MASTER';
}

function showPanel(id) {
  document.querySelectorAll('.panel').forEach(panel => panel.classList.toggle('active', panel.id === id));
  document.querySelectorAll('.tab').forEach(tab => tab.classList.toggle('active', tab.dataset.tab === id));
  if (id === 'appointmentsPanel') loadAppointments();
  if (id === 'servicesPanel') loadServices();
  if (id === 'usersPanel') loadUsers();
  if (id === 'schedulePanel') loadSchedules();
  if (id === 'statisticsPanel') loadStatistics();
}

async function loadCurrentUser() {
  currentUser = await api('/api/auth/me');
  document.getElementById('currentUser').textContent = `${currentUser.fullName} · ${roleName(currentUser.role)}`;
  document.querySelectorAll('.admin-only').forEach(element => element.classList.toggle('hidden', !isAdmin()));
  document.getElementById('bookingTab').classList.toggle('hidden', !isClient());
  document.querySelectorAll('.client-only').forEach(element => element.classList.toggle('hidden', !isClient()));
  document.getElementById('profileName').value = currentUser.fullName || '';
  document.getElementById('profileEmail').value = currentUser.email || '';
  document.getElementById('profilePhone').value = currentUser.phone || '';
  if (isClient()) showPanel('bookingPanel');
  if (isMaster()) showPanel('appointmentsPanel');
  if (isAdmin()) showPanel('appointmentsPanel');
  await loadServices();
  if (isClient()) await loadBookingLists();
  if (isAdmin()) await loadMasters();
}

function roleName(role) {
  return ({CLIENT: 'Клиент', MASTER: 'Мастер', ADMIN: 'Администратор'})[role] || role;
}

function statusName(status) {
  return ({BOOKED: 'Запланирована', COMPLETED: 'Завершена', CANCELLED: 'Отменена'})[status] || status;
}

async function loadServices() {
  try {
    const query = document.getElementById('serviceSearch')?.value || '';
    const sort = document.getElementById('serviceSort')?.value || 'name';
    services = await api(`/api/services?q=${encodeURIComponent(query)}&sort=${encodeURIComponent(sort)}`);
    const body = document.getElementById('servicesTable');
    const emptyMessage = query.trim()
      ? 'Услуги по вашему запросу не найдены'
      : isAdmin() ? 'Услуг пока нет' : 'Доступных услуг пока нет';
    const columnCount = isAdmin() ? 5 : 4;
    body.innerHTML = services.map(service => `<tr>
      <td>${escapeHtml(service.name)}</td><td>${escapeHtml(service.description)}</td>
      <td>${service.durationMinutes} мин.</td><td>${Number(service.price).toLocaleString('ru-RU')} ₽</td>
      ${isAdmin() ? `<td><div class="row-actions"><button class="button light tiny" data-edit-service="${service.id}">Изменить</button><button class="button danger tiny" data-delete-service="${service.id}">Удалить</button></div></td>` : ''}
    </tr>`).join('') || `<tr><td colspan="${columnCount}" class="empty">${emptyMessage}</td></tr>`;
    if (isClient()) fillOptions('bookingService', services.filter(item => item.active), 'Выберите услугу', item => `${item.name} — ${item.durationMinutes} мин.`, 'Нет доступных услуг для записи');
  } catch (error) {
    notify(error.message, true);
  }
}

async function loadBookingLists() {
  await loadMasters();
  const date = document.getElementById('bookingDate');
  const tomorrow = new Date();
  tomorrow.setDate(tomorrow.getDate() + 1);
  date.min = tomorrow.toISOString().slice(0, 10);
  date.value = date.min;
}

async function loadMasters() {
  const masters = await api('/api/masters');
  fillOptions('bookingMaster', masters, 'Выберите мастера', item => item.fullName, 'Мастера пока не добавлены');
  fillOptions('scheduleMaster', masters, 'Выберите мастера', item => item.fullName, 'Нет мастеров для настройки расписания');
}

function fillOptions(id, items, placeholder, label, emptyMessage = 'Нет доступных вариантов') {
  const select = document.getElementById(id);
  if (!select) return;
  const previous = select.value;
  select.disabled = items.length === 0;
  if (items.length === 0) {
    select.innerHTML = `<option value="">${escapeHtml(emptyMessage)}</option>`;
    return;
  }
  select.innerHTML = `<option value="">${escapeHtml(placeholder)}</option>` + items.map(item => `<option value="${item.id}">${escapeHtml(label(item))}</option>`).join('');
  if (items.some(item => String(item.id) === previous)) select.value = previous;
}

async function loadSlots() {
  const serviceId = document.getElementById('bookingService').value;
  const masterId = document.getElementById('bookingMaster').value;
  const date = document.getElementById('bookingDate').value;
  const timeSelect = document.getElementById('bookingTime');
  if (!serviceId || !masterId || !date) {
    timeSelect.innerHTML = '<option value="">Выберите услугу, мастера и дату</option>';
    return;
  }
  try {
    const slots = await api(`/api/slots?serviceId=${serviceId}&masterId=${masterId}&date=${date}`);
    timeSelect.innerHTML = slots.length
      ? '<option value="">Выберите время</option>' + slots.map(slot => `<option value="${slot.time}">${slot.time}</option>`).join('')
      : '<option value="">Свободного времени нет</option>';
    notify(slots.length ? `Найдено свободных интервалов: ${slots.length}` : 'На выбранную дату свободного времени нет');
  } catch (error) {
    timeSelect.innerHTML = '<option value="">Время недоступно</option>';
    notify(error.message, true);
  }
}

async function createBooking(event) {
  event.preventDefault();
  try {
    await api('/api/appointments', {method: 'POST', body: {
      serviceId: Number(document.getElementById('bookingService').value),
      masterId: Number(document.getElementById('bookingMaster').value),
      date: document.getElementById('bookingDate').value,
      time: document.getElementById('bookingTime').value
    }});
    notify('Запись успешно создана');
    document.getElementById('bookingTime').innerHTML = '<option value="">Выберите свободное время</option>';
    showPanel('appointmentsPanel');
  } catch (error) {
    notify(error.message, true);
  }
}

async function saveProfile(event) {
  event.preventDefault();
  try {
    currentUser = await api('/api/auth/profile', {method: 'PUT', body: {
      fullName: document.getElementById('profileName').value,
      phone: document.getElementById('profilePhone').value
    }});
    document.getElementById('currentUser').textContent = `${currentUser.fullName} · ${roleName(currentUser.role)}`;
    notify('Личные данные сохранены');
  } catch (error) {
    notify(error.message, true);
  }
}

async function loadAppointments() {
  try {
    const query = document.getElementById('appointmentSearch').value;
    const sort = document.getElementById('appointmentSort').value;
    const rows = await api(`/api/appointments?q=${encodeURIComponent(query)}&sort=${encodeURIComponent(sort)}`);
    const emptyMessage = query.trim() ? 'Записи по вашему запросу не найдены' : 'Записей пока нет';
    document.getElementById('appointmentsTable').innerHTML = rows.map(item => {
      let action = '';
      if (isClient() && item.status === 'BOOKED') action = `<button class="button danger tiny" data-cancel="${item.id}">Отменить</button>`;
      if (isMaster() && item.status === 'BOOKED') action = `<button class="button secondary tiny" data-complete="${item.id}">Завершить</button>`;
      if (isAdmin() && item.status === 'BOOKED') action = `<button class="button secondary tiny" data-admin-complete="${item.id}">Завершить</button>`;
      return `<tr><td>${escapeHtml(item.clientName)}</td><td>${escapeHtml(item.masterName)}</td><td>${escapeHtml(item.serviceName)}</td><td>${escapeHtml(item.startAt.replace('T', ' ').slice(0, 16))}</td><td><span class="status ${item.status.toLowerCase()}">${statusName(item.status)}</span></td><td>${action}</td></tr>`;
    }).join('') || `<tr><td colspan="6" class="empty">${emptyMessage}</td></tr>`;
  } catch (error) {
    notify(error.message, true);
  }
}

async function loadUsers() {
  try {
    const query = document.getElementById('userSearch').value;
    const sort = document.getElementById('userSort').value;
    const rows = await api(`/api/users?q=${encodeURIComponent(query)}&sort=${encodeURIComponent(sort)}`);
    const emptyMessage = query.trim() ? 'Пользователи по вашему запросу не найдены' : 'Пользователей пока нет';
    document.getElementById('usersTable').innerHTML = rows.map(user => `<tr>
      <td>${escapeHtml(user.fullName)}</td><td>${escapeHtml(user.email)}</td><td>${escapeHtml(user.phone || '—')}</td>
      <td><select data-role-select="${user.id}"><option value="CLIENT" ${user.role === 'CLIENT' ? 'selected' : ''}>Клиент</option><option value="MASTER" ${user.role === 'MASTER' ? 'selected' : ''}>Мастер</option><option value="ADMIN" ${user.role === 'ADMIN' ? 'selected' : ''}>Администратор</option></select></td>
      <td><div class="row-actions"><button class="button secondary tiny" data-save-role="${user.id}">Сохранить</button>${user.role === 'MASTER' ? `<button class="button danger tiny" data-delete-master="${user.id}">Удалить мастера</button>` : ''}</div></td></tr>`).join('') || `<tr><td colspan="5" class="empty">${emptyMessage}</td></tr>`;
  } catch (error) {
    notify(error.message, true);
  }
}

async function loadSchedules() {
  try {
    const query = document.getElementById('scheduleSearch')?.value || '';
    const sort = document.getElementById('scheduleSort')?.value || 'masterName';
    const rows = await api(`/api/schedules?q=${encodeURIComponent(query)}&sort=${encodeURIComponent(sort)}`);
    const emptyMessage = query.trim() ? 'Расписание по вашему запросу не найдено' : 'Расписание пока не задано';
    document.getElementById('scheduleTable').innerHTML = rows.map(item => `<tr><td>${escapeHtml(item.masterName)}</td><td>${escapeHtml(item.dayName)}</td><td>${item.startTime}</td><td>${item.endTime}</td>${isAdmin() ? `<td><div class="row-actions"><button class="button light tiny" data-edit-schedule="${item.id}">Изменить</button><button class="button danger tiny" data-delete-schedule="${item.id}">Удалить</button></div></td>` : ''}</tr>`).join('') || `<tr><td colspan="${isAdmin() ? 5 : 4}" class="empty">${emptyMessage}</td></tr>`;
    if (isAdmin()) await loadMasters();
  } catch (error) {
    notify(error.message, true);
  }
}

async function loadStatistics() {
  try {
    const stats = await api('/api/statistics');
    const values = [
      ['Пользователи', stats.totalUsers],
      ['Всего записей', stats.totalAppointments],
      ['Запланировано', stats.bookedAppointments],
      ['Завершено', stats.completedAppointments],
      ['Отменено', stats.cancelledAppointments],
      ['Среднее ожидание', `${stats.averageWaitingMinutes} мин.`]
    ];
    document.getElementById('statisticsCards').innerHTML = values.map(([label, value]) => `<article class="stat-card"><span>${label}</span><b>${value}</b></article>`).join('');
  } catch (error) {
    notify(error.message, true);
  }
}

function resetServiceForm() {
  document.getElementById('serviceForm').reset();
  document.getElementById('serviceId').value = '';
  document.getElementById('serviceDuration').value = 60;
  document.getElementById('serviceActive').checked = true;
  document.getElementById('serviceFormTitle').textContent = 'Добавить услугу';
}

async function saveService(event) {
  event.preventDefault();
  const id = document.getElementById('serviceId').value;
  const body = {
    name: document.getElementById('serviceName').value,
    description: document.getElementById('serviceDescription').value,
    durationMinutes: Number(document.getElementById('serviceDuration').value),
    price: Number(document.getElementById('servicePrice').value),
    active: document.getElementById('serviceActive').checked
  };
  try {
    await api(id ? `/api/services/${id}` : '/api/services', {method: id ? 'PUT' : 'POST', body});
    resetServiceForm();
    await loadServices();
    notify('Данные услуги сохранены');
  } catch (error) {
    notify(error.message, true);
  }
}

function resetUserForm() {
  document.getElementById('userForm').reset();
  document.getElementById('userRole').value = 'CLIENT';
}

async function saveUser(event) {
  event.preventDefault();
  const body = {
    fullName: document.getElementById('userFullName').value,
    email: document.getElementById('userEmail').value,
    phone: document.getElementById('userPhone').value,
    password: document.getElementById('userPassword').value,
    role: document.getElementById('userRole').value
  };
  try {
    await api('/api/users', {method: 'POST', body});
    resetUserForm();
    await loadUsers();
    await loadMasters();
    await loadSchedules();
    notify('Пользователь создан');
  } catch (error) {
    notify(error.message, true);
  }
}

function resetScheduleForm() {
  document.getElementById('scheduleForm').reset();
  document.getElementById('scheduleId').value = '';
  document.getElementById('scheduleStart').value = '09:00';
  document.getElementById('scheduleEnd').value = '18:00';
  document.getElementById('scheduleFormTitle').textContent = 'Добавить рабочее время';
}

async function saveSchedule(event) {
  event.preventDefault();
  const id = document.getElementById('scheduleId').value;
  const body = {
    masterId: Number(document.getElementById('scheduleMaster').value),
    dayOfWeek: Number(document.getElementById('scheduleDay').value),
    startTime: document.getElementById('scheduleStart').value,
    endTime: document.getElementById('scheduleEnd').value
  };
  try {
    await api(id ? `/api/schedules/${id}` : '/api/schedules', {method: id ? 'PUT' : 'POST', body});
    resetScheduleForm();
    await loadSchedules();
    notify('Рабочее время сохранено');
  } catch (error) {
    notify(error.message, true);
  }
}

document.getElementById('tabs').addEventListener('click', event => {
  const tab = event.target.closest('[data-tab]');
  if (tab && !tab.classList.contains('hidden')) showPanel(tab.dataset.tab);
});
document.getElementById('logoutButton').addEventListener('click', async () => {
  try {
    await api('/logout', {method: 'POST'});
  } finally {
    location.href = '/login.html';
  }
});
['bookingService', 'bookingMaster', 'bookingDate'].forEach(id => {
  document.getElementById(id).addEventListener('change', loadSlots);
});
document.getElementById('bookingForm').addEventListener('submit', createBooking);
document.getElementById('profileForm').addEventListener('submit', saveProfile);
document.getElementById('serviceForm').addEventListener('submit', saveService);
document.getElementById('serviceReset').addEventListener('click', resetServiceForm);
document.getElementById('scheduleForm').addEventListener('submit', saveSchedule);
document.getElementById('userForm').addEventListener('submit', saveUser);
document.getElementById('userReset').addEventListener('click', resetUserForm);
document.getElementById('scheduleReset').addEventListener('click', resetScheduleForm);
document.getElementById('appointmentSearchButton').addEventListener('click', loadAppointments);
document.getElementById('serviceSearchButton').addEventListener('click', loadServices);
document.getElementById('userSearchButton').addEventListener('click', loadUsers);
document.getElementById('userSort').addEventListener('change', loadUsers);
document.getElementById('scheduleSearchButton').addEventListener('click', loadSchedules);
document.getElementById('scheduleSearch').addEventListener('keydown', event => {
  if (event.key === 'Enter') {
    event.preventDefault();
    loadSchedules();
  }
});
document.getElementById('scheduleSort').addEventListener('change', loadSchedules);

document.addEventListener('click', async event => {
  const edit = event.target.closest('[data-edit-service]');
  const remove = event.target.closest('[data-delete-service]');
  const cancel = event.target.closest('[data-cancel]');
  const complete = event.target.closest('[data-complete], [data-admin-complete]');
  const saveRole = event.target.closest('[data-save-role]');
  const deleteSchedule = event.target.closest('[data-delete-schedule]');
  const deleteMaster = event.target.closest('[data-delete-master]');
  const editSchedule = event.target.closest('[data-edit-schedule]');
  try {
    if (edit) {
      const service = services.find(item => item.id === Number(edit.dataset.editService));
      if (!service) return;
      document.getElementById('serviceId').value = service.id;
      document.getElementById('serviceName').value = service.name;
      document.getElementById('serviceDescription').value = service.description;
      document.getElementById('serviceDuration').value = service.durationMinutes;
      document.getElementById('servicePrice').value = service.price;
      document.getElementById('serviceActive').checked = service.active;
      document.getElementById('serviceFormTitle').textContent = 'Изменить услугу';
      document.getElementById('serviceName').focus();
    }
    if (remove && confirm('Удалить эту услугу?')) {
      await api(`/api/services/${remove.dataset.deleteService}`, {method: 'DELETE'});
      await loadServices();
      notify('Услуга удалена');
    }
    if (cancel && confirm('Отменить запись?')) {
      await api(`/api/appointments/${cancel.dataset.cancel}/cancel`, {method: 'POST'});
      await loadAppointments();
      notify('Запись отменена');
    }
    if (complete) {
      const id = complete.dataset.complete || complete.dataset.adminComplete;
      await api(`/api/appointments/${id}/status`, {method: 'PATCH', body: {status: 'COMPLETED'}});
      await loadAppointments();
      notify('Запись отмечена как завершённая');
    }
    if (saveRole) {
      const id = saveRole.dataset.saveRole;
      const role = document.querySelector(`[data-role-select="${id}"]`).value;
      await api(`/api/users/${id}/role`, {method: 'PATCH', body: {role}});
      await loadUsers();
      await loadMasters();
      await loadSchedules();
      notify('Роль пользователя изменена. Для применения новых прав ему нужно войти повторно.');
    }
    if (deleteMaster && confirm('Удалить мастера, его расписание и все связанные записи? Это действие нельзя отменить.')) {
      await api(`/api/masters/${deleteMaster.dataset.deleteMaster}`, {method: 'DELETE'});
      await loadUsers();
      await loadMasters();
      await loadSchedules();
      await loadAppointments();
      notify('Мастер и связанные данные удалены');
    }
    if (editSchedule) {
      const sort = document.getElementById('scheduleSort')?.value || 'masterName';
      const rows = await api(`/api/schedules?sort=${encodeURIComponent(sort)}`);
      const schedule = rows.find(item => item.id === Number(editSchedule.dataset.editSchedule));
      if (!schedule) return;
      document.getElementById('scheduleId').value = schedule.id;
      document.getElementById('scheduleMaster').value = schedule.masterId;
      document.getElementById('scheduleDay').value = schedule.dayOfWeek;
      document.getElementById('scheduleStart').value = schedule.startTime;
      document.getElementById('scheduleEnd').value = schedule.endTime;
      document.getElementById('scheduleFormTitle').textContent = 'Изменить рабочее время';
      document.getElementById('scheduleFormTitle').scrollIntoView({behavior: 'smooth', block: 'center'});
    }
    if (deleteSchedule && confirm('Удалить рабочее время?')) {
      await api(`/api/schedules/${deleteSchedule.dataset.deleteSchedule}`, {method: 'DELETE'});
      resetScheduleForm();
      await loadSchedules();
      notify('Рабочее время удалено');
    }
  } catch (error) {
    notify(error.message, true);
  }
});

(async function start() {
  try {
    await fetch('/api/auth/csrf');
    await loadCurrentUser();
  } catch (error) {
    if (error.message !== 'Требуется авторизация') notify(error.message, true);
  }
})();
