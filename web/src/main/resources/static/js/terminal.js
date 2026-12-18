// TN5250 web terminal — vanilla ES6, no build step, no frameworks.
(() => {
    'use strict';

    const body = document.body;
    const systemId = body.dataset.systemId;
    const wsPath = body.dataset.wsUrl;
    const canvas = document.getElementById('terminal-canvas');
    const ctx = canvas.getContext('2d');
    const statusEl = document.getElementById('status');
    const cursorPosEl = document.getElementById('cursor-pos');
    const noticeEl = document.getElementById('notice');

    const FONT_SIZE = 16;
    const FONT = FONT_SIZE + "px 'IBM 3270', 'Courier New', monospace";
    const LINE_HEIGHT_MULT = 1.25;

    const COLOR_MAP = {
        GREEN: '#33ff33',
        WHITE: '#ffffff',
        RED: '#ff5555',
        TURQUOISE: '#55ffff',
        YELLOW: '#ffff55',
        PINK: '#ff55ff',
        BLUE: '#5599ff'
    };

    let rows = 24;
    let cols = 80;
    let cellWidth = 0;
    let cellHeight = 0;

    // Sparse cell map keyed "r:c" -> {r,c,ch,fg,bg,bold,underline,reverse}. Only ever cleared
    // on a rows/cols change or a fresh CONNECT — SCREEN_UPDATE frames carry dirty cells only,
    // so clearing on every frame would throw away everything not just re-sent.
    const cells = new Map();

    let cursorRow = 0;
    let cursorCol = 0;
    let cursorVisible = true;
    let keyboardLocked = true;
    let ws = null;

    function colorFor(name) {
        return COLOR_MAP[name] || COLOR_MAP.GREEN;
    }

    function bgColorFor(name) {
        return name === 'BLACK' || !name ? '#000000' : colorFor(name);
    }

    function measureCell() {
        ctx.font = FONT;
        cellWidth = Math.ceil(ctx.measureText('W').width);
        cellHeight = Math.ceil(FONT_SIZE * LINE_HEIGHT_MULT);
    }

    function resizeCanvas() {
        canvas.width = cellWidth * cols;
        canvas.height = cellHeight * rows;
    }

    function resetScreen(newRows, newCols) {
        rows = newRows;
        cols = newCols;
        cells.clear();
        resizeCanvas();
    }

    function render() {
        ctx.font = FONT;
        ctx.textBaseline = 'top';
        ctx.fillStyle = '#000000';
        ctx.fillRect(0, 0, canvas.width, canvas.height);

        for (const cell of cells.values()) {
            const x = cell.c * cellWidth;
            const y = cell.r * cellHeight;

            let fg = colorFor(cell.fg);
            let bg = bgColorFor(cell.bg);
            if (cell.reverse) {
                const tmp = fg;
                fg = bg;
                bg = tmp;
            }

            if (bg !== '#000000') {
                ctx.fillStyle = bg;
                ctx.fillRect(x, y, cellWidth, cellHeight);
            }

            if (cell.ch && cell.ch !== ' ') {
                ctx.fillStyle = fg;
                ctx.fillText(cell.ch, x, y);
            }

            if (cell.underline) {
                ctx.strokeStyle = fg;
                ctx.beginPath();
                ctx.moveTo(x, y + cellHeight - 2);
                ctx.lineTo(x + cellWidth, y + cellHeight - 2);
                ctx.stroke();
            }
        }

        if (cursorVisible && !keyboardLocked) {
            ctx.globalAlpha = 0.5;
            ctx.fillStyle = COLOR_MAP.GREEN;
            ctx.fillRect(cursorCol * cellWidth, cursorRow * cellHeight, cellWidth, cellHeight);
            ctx.globalAlpha = 1.0;
        }
    }

    function setStatus(state) {
        statusEl.textContent = state;
        statusEl.className = 'status status-' + state.toLowerCase();
    }

    function applyScreenUpdate(msg) {
        if (msg.rows !== rows || msg.cols !== cols) {
            resetScreen(msg.rows, msg.cols);
        }
        for (const cell of msg.cells) {
            cells.set(cell.r + ':' + cell.c, cell);
        }
        cursorRow = msg.cursorRow;
        cursorCol = msg.cursorCol;
        keyboardLocked = msg.keyboardLocked;
        noticeEl.textContent = '';
        cursorPosEl.textContent = 'Row ' + (cursorRow + 1) + ', Col ' + (cursorCol + 1);
        render();
    }

    function connectSocket() {
        const proto = location.protocol === 'https:' ? 'wss://' : 'ws://';
        ws = new WebSocket(proto + location.host + wsPath);

        ws.addEventListener('open', () => {
            cells.clear();
            render();
            ws.send(JSON.stringify({type: 'CONNECT', systemId: systemId}));
        });

        ws.addEventListener('message', (event) => {
            let msg;
            try {
                msg = JSON.parse(event.data);
            } catch (e) {
                console.error('Malformed frame from server', e);
                return;
            }
            switch (msg.type) {
                case 'SCREEN_UPDATE':
                    applyScreenUpdate(msg);
                    break;
                case 'NOTICE':
                    noticeEl.textContent = msg.message;
                    break;
                case 'KEYBOARD':
                    keyboardLocked = msg.locked;
                    render();
                    break;
                case 'STATE':
                    setStatus(msg.state);
                    if (msg.state !== 'CONNECTED') {
                        keyboardLocked = true;
                    }
                    if (msg.state === 'DISCONNECTED') {
                        cells.clear();
                        render();
                    }
                    break;
                case 'ERROR':
                    setStatus('ERROR');
                    console.error('Terminal error:', msg.message);
                    break;
                default:
                    console.warn('Unknown message type', msg.type);
            }
        });

        ws.addEventListener('close', () => {
            setStatus('DISCONNECTED');
            keyboardLocked = true;
        });

        ws.addEventListener('error', () => {
            setStatus('ERROR');
        });
    }

    function send(message) {
        if (ws && ws.readyState === WebSocket.OPEN) {
            ws.send(JSON.stringify(message));
        }
    }

    function sendAid(key) {
        send({type: 'AID', key: key});
    }

    function sendChar(ch) {
        send({type: 'CHAR', char: ch});
    }

    const EDIT_KEYS = {
        ArrowLeft: 'LEFT',
        ArrowRight: 'RIGHT',
        ArrowUp: 'UP',
        ArrowDown: 'DOWN',
        Home: 'HOME',
        End: 'END',
        Backspace: 'BACKSPACE',
        Delete: 'DELETE'
    };

    // Returns the local editing key for a keydown event, or null.
    function editKeyFor(e) {
        if (e.altKey) {
            return e.code === 'KeyR' && !e.ctrlKey ? 'RESET' : null;
        }
        if (e.ctrlKey || e.metaKey) {
            if (e.ctrlKey && e.code === 'NumpadAdd') {
                return 'FIELD_PLUS';
            }
            if (e.ctrlKey && e.code === 'NumpadSubtract') {
                return 'FIELD_MINUS';
            }
            return e.ctrlKey && e.key === 'Enter' ? 'FIELD_EXIT' : null;
        }
        if (e.key === 'Tab') {
            return e.shiftKey ? 'BACKTAB' : 'TAB';
        }
        return EDIT_KEYS[e.key] || null;
    }

    canvas.addEventListener('mousedown', (e) => {
        canvas.focus();
        // The canvas may be scaled by CSS, so convert from displayed to drawn pixels.
        const box = canvas.getBoundingClientRect();
        const x = (e.clientX - box.left) * canvas.width / box.width;
        const y = (e.clientY - box.top) * canvas.height / box.height;
        send({type: 'CURSOR', row: Math.floor(y / cellHeight), col: Math.floor(x / cellWidth)});
    });

    const FUNCTION_KEY_RE = /^F(\d{1,2})$/;

    canvas.addEventListener('keydown', (e) => {
        // Attention interrupts the running program, so it works while the keyboard is locked.
        if (e.altKey && !e.ctrlKey && e.code === 'KeyA') {
            e.preventDefault();
            sendAid('ATTN');
            return;
        }

        const editKey = editKeyFor(e);
        if (editKey === 'RESET') {
            e.preventDefault();
            send({type: 'EDIT', key: editKey});
            return;
        }

        if (keyboardLocked) {
            e.preventDefault();
            return;
        }

        if (editKey) {
            e.preventDefault();
            send({type: 'EDIT', key: editKey});
            return;
        }

        if (e.key === 'Enter') {
            e.preventDefault();
            sendAid('ENTER');
            return;
        }
        if (e.key === 'Escape') {
            e.preventDefault();
            sendAid('CLEAR');
            return;
        }
        if (e.key === 'PageUp') {
            e.preventDefault();
            sendAid('PAGE_UP');
            return;
        }
        if (e.key === 'PageDown') {
            e.preventDefault();
            sendAid('PAGE_DOWN');
            return;
        }
        if (e.key === 'PrintScreen') {
            e.preventDefault();
            sendAid('PRINT');
            return;
        }

        const fMatch = FUNCTION_KEY_RE.exec(e.key);
        if (fMatch) {
            e.preventDefault();
            let n = parseInt(fMatch[1], 10);
            if (n >= 1 && n <= 12) {
                if (e.shiftKey) {
                    n += 12;
                }
                sendAid('F' + n);
            } else if (n >= 13 && n <= 24) {
                sendAid('F' + n);
            }
            return;
        }

        if (e.key.length === 1 && !e.ctrlKey && !e.altKey && !e.metaKey) {
            e.preventDefault();
            sendChar(e.key);
        }
    });

    measureCell();
    resizeCanvas();
    render();
    canvas.focus();

    setInterval(() => {
        cursorVisible = !cursorVisible;
        render();
    }, 530);

    connectSocket();
})();
