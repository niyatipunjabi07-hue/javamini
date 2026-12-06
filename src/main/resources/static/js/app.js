const state = {
    student: null,
    aptitude: { category: 'Quantitative Aptitude', questions: [], index: 0, answers: {}, results: {} },
    technical: { role: 'FRONTEND_DEVELOPER', subtab: 'mcq', questions: [], index: 0, answers: {}, results: {} },
    mock: { attemptId: null, questions: [], index: 0, answers: {}, timerInterval: null, remainingSeconds: 0 }
};

const ROLE_LABELS = {
    FRONTEND_DEVELOPER: 'Frontend Developer',
    BACKEND_DEVELOPER: 'Backend Developer',
    DATA_ANALYST: 'Data Analyst'
};

document.addEventListener('DOMContentLoaded', () => {
    document.getElementById('navToggle').addEventListener('click', () => {
        document.getElementById('navLinks').classList.toggle('open');
    });
    checkSession();
});

async function apiFetch(url, options = {}) {
    const res = await fetch(url, {
        credentials: 'same-origin',
        headers: options.body instanceof FormData ? {} : { 'Content-Type': 'application/json', ...(options.headers || {}) },
        ...options
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
        throw new Error(data.error || `Request failed (${res.status})`);
    }
    return data;
}

// --- AUTHENTICATION ---
async function checkSession() {
    try {
        const student = await apiFetch('/api/auth/me');
        onAuthenticated(student);
    } catch {
        showAuthView();
    }
}

function showAuthView() {
    state.student = null;
    document.getElementById('navbar').classList.add('hidden');
    document.querySelectorAll('.view').forEach(v => v.classList.add('hidden'));
    document.getElementById('auth-view').classList.remove('hidden');
}

function switchAuthTab(tab) {
    document.getElementById('tabLogin').classList.toggle('active', tab === 'login');
    document.getElementById('tabRegister').classList.toggle('active', tab === 'register');
    document.getElementById('loginForm').classList.toggle('hidden', tab !== 'login');
    document.getElementById('registerForm').classList.toggle('hidden', tab !== 'register');
    document.getElementById('loginError').classList.add('hidden');
    document.getElementById('registerError').classList.add('hidden');
    document.getElementById('registerSuccess').classList.add('hidden');
}

async function handleLogin(e) {
    e.preventDefault();
    const errEl = document.getElementById('loginError');
    errEl.classList.add('hidden');
    try {
        const student = await apiFetch('/api/auth/login', {
            method: 'POST',
            body: JSON.stringify({
                email: document.getElementById('loginEmail').value,
                password: document.getElementById('loginPassword').value
            })
        });
        onAuthenticated(student);
    } catch (err) {
        errEl.textContent = err.message;
        errEl.classList.remove('hidden');
    }
}

async function handleRegister(e) {
    e.preventDefault();
    const errEl = document.getElementById('registerError');
    const okEl = document.getElementById('registerSuccess');
    errEl.classList.add('hidden');
    okEl.classList.add('hidden');

    const roles = Array.from(document.querySelectorAll('input[name="regRoles"]:checked')).map(cb => cb.value);
    if (roles.length === 0) {
        errEl.textContent = 'Please select at least one preferred placement role.';
        errEl.classList.remove('hidden');
        return;
    }

    try {
        const res = await apiFetch('/api/auth/register', {
            method: 'POST',
            body: JSON.stringify({
                name: document.getElementById('regName').value,
                email: document.getElementById('regEmail').value,
                password: document.getElementById('regPassword').value,
                preferredRoles: roles
            })
        });
        okEl.textContent = res.message;
        okEl.classList.remove('hidden');
        e.target.reset();
    } catch (err) {
        errEl.textContent = err.message;
        errEl.classList.remove('hidden');
    }
}

async function logout() {
    await apiFetch('/api/auth/logout', { method: 'POST' }).catch(() => {});
    clearMockTimer();
    showAuthView();
}

function onAuthenticated(student) {
    state.student = student;
    document.getElementById('auth-view').classList.add('hidden');
    document.getElementById('navbar').classList.remove('hidden');
    document.getElementById('navUserName').textContent = student.name;
    document.getElementById('dashStudentName').textContent = student.name;

    const badgesEl = document.getElementById('dashRoleBadges');
    badgesEl.innerHTML = (student.preferredRoles || []).map(r =>
        `<span class="role-badge" onclick="openRolePrep('${r}')" style="cursor:pointer" title="Open ${ROLE_LABELS[r] || r} Prep">${ROLE_LABELS[r] || r}</span>`
    ).join('');

    if (student.preferredRoles && student.preferredRoles.length > 0) {
        state.technical.role = student.preferredRoles[0];
        document.getElementById('resumeRole').value = student.preferredRoles[0];
    }

    navigateTo('dashboard');
}

// --- NAVIGATION ---
function navigateTo(viewName) {
    document.getElementById('navLinks').classList.remove('open');
    document.querySelectorAll('.nav-link').forEach(btn => {
        btn.classList.toggle('active', btn.dataset.view === viewName);
    });
    document.querySelectorAll('.view').forEach(v => v.classList.add('hidden'));
    document.getElementById(`${viewName}-view`).classList.remove('hidden');

    if (viewName === 'aptitude' && state.aptitude.questions.length === 0) {
        loadAptitudeQuestions();
    } else if (viewName === 'technical') {
        syncTechRoleTabUI();
        loadTechnicalQuestions();
        loadInterviewQA();
    } else if (viewName === 'mock-test') {
        loadMockTestInfo();
    }
}

function openRolePrep(role) {
    state.technical.role = role;
    navigateTo('technical');
}

// --- DATASET IMPORT ---
async function handleDatasetImport(e) {
    e.preventDefault();
    const fileInput = document.getElementById('csvFileInput');
    const resEl = document.getElementById('importResult');
    resEl.className = 'alert hidden';

    if (!fileInput.files.length) return;
    const formData = new FormData();
    formData.append('file', fileInput.files[0]);

    try {
        const data = await apiFetch('/api/questions/import', { method: 'POST', body: formData });
        resEl.className = 'alert alert-success';
        resEl.textContent = `Imported: ${data.importedCount} | Skipped Duplicates: ${data.skippedDuplicates} | Errors: ${(data.errors || []).length}`;
        resEl.classList.remove('hidden');
        fileInput.value = '';
    } catch (err) {
        resEl.className = 'alert alert-error';
        resEl.textContent = err.message;
        resEl.classList.remove('hidden');
    }
}

// --- APTITUDE PRACTICE ---
function selectAptitudeCategory(category, btnEl) {
    state.aptitude.category = category;
    document.querySelectorAll('#aptitudeCategories .pill').forEach(p => p.classList.remove('active'));
    btnEl.classList.add('active');
    loadAptitudeQuestions();
}

async function loadAptitudeQuestions() {
    const diff = document.getElementById('aptDifficulty').value;
    const url = `/api/questions/aptitude?category=${encodeURIComponent(state.aptitude.category)}&difficulty=${encodeURIComponent(diff)}`;
    const container = document.getElementById('aptitudeContainer');
    container.innerHTML = '<p class="muted">Loading questions...</p>';

    try {
        const questions = await apiFetch(url);
        state.aptitude.questions = questions;
        state.aptitude.index = 0;
        renderPracticeQuestion('aptitude', container);
    } catch (err) {
        container.innerHTML = `<div class="alert alert-error">${err.message}</div>`;
    }
}

// --- TECHNICAL PREP ---
function selectTechRole(role, btnEl) {
    state.technical.role = role;
    syncTechRoleTabUI();
    loadTechnicalQuestions();
    loadInterviewQA();
}

function syncTechRoleTabUI() {
    document.querySelectorAll('#techRoleTabs .pill').forEach(p => {
        p.classList.toggle('active', p.dataset.role === state.technical.role);
    });
}

function switchTechSubtab(subtab) {
    state.technical.subtab = subtab;
    document.getElementById('subtabMcq').classList.toggle('active', subtab === 'mcq');
    document.getElementById('subtabQa').classList.toggle('active', subtab === 'qa');
    document.getElementById('techMcqSection').classList.toggle('hidden', subtab !== 'mcq');
    document.getElementById('techQaSection').classList.toggle('hidden', subtab !== 'qa');
}

async function loadTechnicalQuestions() {
    const diff = document.getElementById('techDifficulty').value;
    const url = `/api/questions/technical?role=${encodeURIComponent(state.technical.role)}&difficulty=${encodeURIComponent(diff)}`;
    const container = document.getElementById('techMcqContainer');
    container.innerHTML = '<p class="muted">Loading technical questions...</p>';

    try {
        const questions = await apiFetch(url);
        state.technical.questions = questions;
        state.technical.index = 0;
        renderPracticeQuestion('technical', container);
    } catch (err) {
        container.innerHTML = `<div class="alert alert-error">${err.message}</div>`;
    }
}

async function loadInterviewQA() {
    const container = document.getElementById('techQaContainer');
    try {
        const list = await apiFetch(`/api/questions/interview-qa?role=${encodeURIComponent(state.technical.role)}`);
        container.innerHTML = list.map(item => `
            <div class="qa-card">
                <span class="badge">${item.topic}</span>
                <h4>${escapeHtml(item.question)}</h4>
                <p>${escapeHtml(item.answer)}</p>
            </div>
        `).join('');
    } catch (err) {
        container.innerHTML = `<div class="alert alert-error">${err.message}</div>`;
    }
}

// --- SHARED PRACTICE QUESTION RENDERER ---
function renderPracticeQuestion(mode, container) {
    const sectionState = state[mode];
    const questions = sectionState.questions;
    if (!questions || questions.length === 0) {
        container.innerHTML = '<div class="panel"><p class="muted">No questions found for this filter.</p></div>';
        return;
    }

    const q = questions[sectionState.index];
    const selectedOpt = sectionState.answers[q.id] || '';
    const evalResult = sectionState.results[q.id];

    const options = [
        { key: 'A', text: q.optionA },
        { key: 'B', text: q.optionB },
        { key: 'C', text: q.optionC },
        { key: 'D', text: q.optionD }
    ];

    container.innerHTML = `
        <div class="question-card">
            <div class="q-meta">
                <span>Question ${sectionState.index + 1} of ${questions.length} • <strong>${escapeHtml(q.topic)}</strong></span>
                <span class="badge">${escapeHtml(q.difficulty)}</span>
            </div>
            <div class="q-text">${escapeHtml(q.questionText)}</div>
            <div class="options-list">
                ${options.map(opt => {
                    let cls = 'option-btn';
                    if (evalResult) {
                        if (opt.key === evalResult.correctAnswer) cls += ' correct';
                        else if (opt.key === evalResult.selectedOption && !evalResult.correct) cls += ' incorrect';
                    } else if (selectedOpt === opt.key) {
                        cls += ' selected';
                    }
                    return `
                        <button class="${cls}" onclick="selectPracticeOption('${mode}', ${q.id}, '${opt.key}')" ${evalResult ? 'disabled' : ''}>
                            <span class="option-key">${opt.key}</span>
                            <span>${escapeHtml(opt.text)}</span>
                        </button>
                    `;
                }).join('')}
            </div>
            <div class="q-actions">
                <button class="btn btn-secondary" onclick="movePracticeQuestion('${mode}', -1)" ${sectionState.index === 0 ? 'disabled' : ''}>← Previous</button>
                <button class="btn btn-primary" onclick="submitPracticeAnswer('${mode}', ${q.id})" ${!selectedOpt || evalResult ? 'disabled' : ''}>Submit Answer</button>
                <button class="btn btn-secondary" onclick="movePracticeQuestion('${mode}', 1)" ${sectionState.index === questions.length - 1 ? 'disabled' : ''}>Next →</button>
            </div>
            ${evalResult ? `
                <div class="feedback-box ${evalResult.correct ? 'correct' : 'incorrect'}">
                    <strong>${evalResult.correct ? '✅ Correct!' : '❌ Incorrect.'}</strong>
                    Correct Answer: <strong>${evalResult.correctAnswer}</strong>
                    <p style="margin-top:6px;">${escapeHtml(evalResult.explanation)}</p>
                </div>
            ` : ''}
        </div>
    `;
}

function selectPracticeOption(mode, qId, optKey) {
    state[mode].answers[qId] = optKey;
    const container = document.getElementById(mode === 'aptitude' ? 'aptitudeContainer' : 'techMcqContainer');
    renderPracticeQuestion(mode, container);
}

function movePracticeQuestion(mode, delta) {
    state[mode].index += delta;
    const container = document.getElementById(mode === 'aptitude' ? 'aptitudeContainer' : 'techMcqContainer');
    renderPracticeQuestion(mode, container);
}

async function submitPracticeAnswer(mode, qId) {
    const selectedOption = state[mode].answers[qId];
    if (!selectedOption) return;
    try {
        const res = await apiFetch('/api/questions/evaluate', {
            method: 'POST',
            body: JSON.stringify({ questionId: qId, selectedOption })
        });
        state[mode].results[qId] = res;
        const container = document.getElementById(mode === 'aptitude' ? 'aptitudeContainer' : 'techMcqContainer');
        renderPracticeQuestion(mode, container);
    } catch (err) {
        alert(err.message);
    }
}

// --- MINI MOCK TEST ---
async function loadMockTestInfo() {
    try {
        const info = await apiFetch('/api/mock-tests/info');
        document.getElementById('mockInfoQuestions').textContent = info.totalQuestions;
        document.getElementById('mockInfoDuration').textContent = `${info.durationMinutes} min`;
    } catch {}
}

async function startMockTest() {
    try {
        const data = await apiFetch('/api/mock-tests/start', { method: 'POST' });
        state.mock.attemptId = data.attemptId;
        state.mock.questions = data.questions;
        state.mock.index = 0;
        state.mock.answers = {};
        state.mock.remainingSeconds = data.durationSeconds;

        document.getElementById('mockPreTest').classList.add('hidden');
        document.getElementById('mockResults').classList.add('hidden');
        document.getElementById('mockActiveTest').classList.remove('hidden');
        document.getElementById('mockTotalNum').textContent = data.totalQuestions;

        renderMockQuestion();
        startMockTimer();
    } catch (err) {
        alert(err.message);
    }
}

function startMockTimer() {
    clearMockTimer();
    updateTimerDisplay();
    state.mock.timerInterval = setInterval(() => {
        state.mock.remainingSeconds--;
        updateTimerDisplay();
        if (state.mock.remainingSeconds <= 0) {
            clearMockTimer();
            submitMockTest(true);
        }
    }, 1000);
}

function clearMockTimer() {
    if (state.mock.timerInterval) {
        clearInterval(state.mock.timerInterval);
        state.mock.timerInterval = null;
    }
}

function updateTimerDisplay() {
    const mins = Math.floor(Math.max(0, state.mock.remainingSeconds) / 60);
    const secs = Math.max(0, state.mock.remainingSeconds) % 60;
    document.getElementById('mockTimerDisplay').textContent =
        `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

function renderMockQuestion() {
    const q = state.mock.questions[state.mock.index];
    document.getElementById('mockCurrentNum').textContent = state.mock.index + 1;
    const selectedOpt = state.mock.answers[q.id] || '';

    const options = [
        { key: 'A', text: q.optionA },
        { key: 'B', text: q.optionB },
        { key: 'C', text: q.optionC },
        { key: 'D', text: q.optionD }
    ];

    document.getElementById('mockQuestionArea').innerHTML = `
        <div class="question-card">
            <div class="q-meta">
                <span>${escapeHtml(q.sectionType)} • ${escapeHtml(q.category)}</span>
                <span class="badge">${escapeHtml(q.difficulty)}</span>
            </div>
            <div class="q-text">${escapeHtml(q.questionText)}</div>
            <div class="options-list">
                ${options.map(opt => `
                    <button class="option-btn ${selectedOpt === opt.key ? 'selected' : ''}" onclick="selectMockOption(${q.id}, '${opt.key}')">
                        <span class="option-key">${opt.key}</span>
                        <span>${escapeHtml(opt.text)}</span>
                    </button>
                `).join('')}
            </div>
            <div class="q-actions">
                <button class="btn btn-secondary" onclick="jumpMockQuestion(${state.mock.index - 1})" ${state.mock.index === 0 ? 'disabled' : ''}>← Previous</button>
                <button class="btn btn-secondary" onclick="jumpMockQuestion(${state.mock.index + 1})" ${state.mock.index === state.mock.questions.length - 1 ? 'disabled' : ''}>Next →</button>
            </div>
        </div>
    `;

    document.getElementById('mockPalette').innerHTML = state.mock.questions.map((item, idx) => {
        const isAnswered = !!state.mock.answers[item.id];
        const isCurrent = idx === state.mock.index;
        return `<button class="palette-btn ${isAnswered ? 'answered' : ''} ${isCurrent ? 'current' : ''}" onclick="jumpMockQuestion(${idx})">${idx + 1}</button>`;
    }).join('');
}

function selectMockOption(qId, optKey) {
    state.mock.answers[qId] = optKey;
    renderMockQuestion();
}

function jumpMockQuestion(idx) {
    if (idx < 0 || idx >= state.mock.questions.length) return;
    state.mock.index = idx;
    renderMockQuestion();
}

async function submitMockTest(isAuto) {
    clearMockTimer();
    try {
        const result = await apiFetch(`/api/mock-tests/${state.mock.attemptId}/submit`, {
            method: 'POST',
            body: JSON.stringify({ answers: state.mock.answers })
        });
        document.getElementById('mockActiveTest').classList.add('hidden');
        document.getElementById('mockResults').classList.remove('hidden');

        document.getElementById('resPercentage').textContent = `${result.percentageScore}%`;
        document.getElementById('resScore').textContent = `${result.totalScore} / ${result.totalQuestions}`;
        document.getElementById('resCorrect').textContent = result.correctAnswers;
        document.getElementById('resIncorrect').textContent = result.incorrectAnswers;

        document.getElementById('mockReviewList').innerHTML = result.review.map((r, i) => `
            <div class="question-card">
                <div class="q-meta">
                    <span>Q${i + 1} • ${escapeHtml(r.category)}</span>
                    <span class="badge" style="background:${r.correct ? 'var(--success-bg)' : 'var(--danger-bg)'};color:${r.correct ? 'var(--success)' : 'var(--danger)'}">
                        ${r.correct ? 'Correct' : 'Incorrect'}
                    </span>
                </div>
                <div class="q-text">${escapeHtml(r.questionText)}</div>
                <p class="muted">Your Answer: <strong>${r.selectedOption || 'Not Answered'}</strong> | Correct Answer: <strong>${r.correctAnswer}</strong></p>
                <p style="margin-top:8px;">${escapeHtml(r.explanation)}</p>
            </div>
        `).join('');

        if (isAuto) {
            alert('Time is up! Your mock test has been automatically submitted.');
        }
    } catch (err) {
        alert(err.message);
    }
}

function resetMockTestView() {
    document.getElementById('mockResults').classList.add('hidden');
    document.getElementById('mockPreTest').classList.remove('hidden');
    loadMockTestInfo();
}

// --- RESUME ANALYZER ---
async function handleResumeAnalyze(e) {
    e.preventDefault();
    const errEl = document.getElementById('resumeError');
    errEl.classList.add('hidden');

    try {
        const data = await apiFetch('/api/resume/analyze', {
            method: 'POST',
            body: JSON.stringify({
                role: document.getElementById('resumeRole').value,
                resumeText: document.getElementById('resumeText').value,
                jobDescription: document.getElementById('jdText').value
            })
        });

        document.getElementById('resumeResultPanel').classList.remove('hidden');
        document.getElementById('resumeMatchPercent').textContent = `${data.matchPercentage}%`;
        document.getElementById('resumeDisclaimer').textContent = data.disclaimer;

        document.getElementById('matchedSkillsList').innerHTML = data.matchedSkills.length
            ? data.matchedSkills.map(s => `<span class="chip matched">${escapeHtml(s)}</span>`).join('')
            : '<span class="muted">No matching skills found.</span>';

        document.getElementById('missingSkillsList').innerHTML = data.missingSkills.length
            ? data.missingSkills.map(s => `<span class="chip missing">${escapeHtml(s)}</span>`).join('')
            : '<span class="muted">Great! All target skills were found.</span>';

        document.getElementById('resumeSuggestionsList').innerHTML = data.suggestions
            .map(s => `<li>${escapeHtml(s)}</li>`).join('');
    } catch (err) {
        errEl.textContent = err.message;
        errEl.classList.remove('hidden');
    }
}

function escapeHtml(str) {
    if (str == null) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}
