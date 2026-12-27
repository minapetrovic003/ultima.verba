let token = "";
let roomCode = "";

async function postJson(url, data) {
    const response = await fetch(url, {
        method: "POST",
        headers: {"Content-Type": "application/json", "X-Token": token},
        body: JSON.stringify(data)
    });
    return response.json();
}

async function investigate() {
    const action = document.getElementById("turn-text").value;
    document.getElementById("game-message").textContent = "Investigating...";
    const result = await postJson("/investigate", {action: action});
    if (result.error) {
        document.getElementById("game-message").textContent = result.error;
    } else {
        document.getElementById("turn-text").value = "";
        document.getElementById("game-message").textContent = "New clue: " + result.clue;
        refreshGame();
    }
}

async function loadCases() {
    const response = await fetch("/cases");
    const titles = await response.json();
    const list = document.getElementById("case-list");

    titles.forEach((title, index) => {
        const option = document.createElement("option");
        option.value = index + 1;
        option.textContent = title;
        list.appendChild(option);
    });

    const aiOption = document.createElement("option");
    aiOption.value = "ai";
    aiOption.textContent = "Generate AI Mystery";
    list.appendChild(aiOption);
}

function enterRoom(result) {
    if (result.error) {
        document.getElementById("message").textContent = result.error;
    } else {
        token = result.token;
        roomCode = result.code;

        document.getElementById("start-screen").hidden = true;
        document.getElementById("room-screen").hidden = false;
        document.getElementById("room-title").textContent = roomCode;

        if (result.fallback) {
            document.getElementById("room-message").textContent =
                "AI generation failed. A normal case was selected.";
        }

        loadCaseInfo();
        refreshRoom();
        setInterval(refreshRoom, 2000);
    }
}

async function refreshRoom() {
    const response = await fetch("/rooms/" + roomCode, {
        headers: {"X-Token": token}
    });

    if (!response.ok) {
        return;
    }

    const room = await response.json();

    document.getElementById("room-case").textContent = room.case;

    const list = document.getElementById("player-list");
    list.innerHTML = "";

    room.players.forEach((name) => {
        const item = document.createElement("li");

        if (name === room.host) {
            item.textContent = name + " (Host)";
        } else {
            item.textContent = name;
        }

        list.appendChild(item);
    });

    const startButton = document.getElementById("start-button");

    startButton.hidden = !room["is-host"];
    startButton.disabled = room.players.length < 2;

    const waitingMessage = document.getElementById("waiting-message");

    if (!room["is-host"]) {
        waitingMessage.textContent = "Waiting for the host to start the game...";
    } else if (room.players.length < 2) {
        waitingMessage.textContent = "Waiting for another player...";
    } else {
        waitingMessage.textContent = "You can start the game.";
    }

    document.getElementById("next-phase-button").hidden =
        !room["is-host"];

    if (room.status !== "waiting") {
        document.getElementById("room-screen").hidden = true;
        document.getElementById("game-screen").hidden = false;
        refreshGame();
    }
}

async function leaveRoom() {
    const inGame = !document.getElementById("game-screen").hidden;

    const message = document.getElementById(
        inGame ? "game-message" : "room-message"
    );

    try {
        const result = await postJson("/leave", {});

        if (result.error) {
            message.textContent = result.error;
        } else if (result.left) {
            window.location.reload();
        }
    } catch (error) {
        message.textContent = "Could not leave the room.";
    }
}

async function startGame() {
    const result = await postJson("/start", {});
    if (result.error) {
        document.getElementById("room-message").textContent = result.error;
    }
}

async function createRoom() {
    const name = document.getElementById("host-name").value.trim();
    const selectedCase = document.getElementById("case-list").value;
    const message = document.getElementById("message");

    if (!name) {
        message.textContent = "Please enter your name.";
        return;
    }

    if (!selectedCase) {
        message.textContent = "Please select a case.";
        return;
    }

    const caseId = selectedCase === "ai" ? "ai" : Number(selectedCase);

    message.textContent = "";

    if (caseId === "ai") {
        setLoading(true);
    }

    try {
        const result = await postJson("/rooms", {
            name: name,
            case: caseId
        });

        enterRoom(result);

    } catch (error) {
        message.textContent = "Could not create room.";
    } finally {
        setLoading(false);
    }
}

async function joinRoom() {
    const name = document.getElementById("player-name").value;
    const code = document.getElementById("room-code").value.toUpperCase();
    const result = await postJson("/rooms/" + code + "/join", {name: name});
    enterRoom(result);
}

function fillList(id, items) {
    const list = document.getElementById(id);
    list.innerHTML = "";
    items.forEach((text) => {
        const item = document.createElement("li");
        item.textContent = text;
        list.appendChild(item);
    });
}

async function loadCaseInfo() {
    try {
        const response = await fetch("/rooms/" + roomCode + "/case");

        if (!response.ok) {
            throw new Error("Case not found");
        }

        const currentCase = await response.json();

        document.getElementById("case-description").textContent =
            currentCase.description;

        const suspects = currentCase.suspects || [];
        const publicInfo = currentCase["public-info"] || [];

        document.getElementById("suspects-box").hidden =
            suspects.length === 0;

        document.getElementById("public-info-box").hidden =
            publicInfo.length === 0;

        fillList("suspect-list", suspects);
        fillList("public-info-list", publicInfo);

    } catch (error) {
        document.getElementById("case-description").textContent =
            "Could not load case information.";
    }
}

let turnEnd = 0;

function showTime() {
    const clock = document.getElementById("turn-clock");
    if (!turnEnd) return;
    const seconds = Math.max(0, Math.ceil((turnEnd - Date.now()) / 1000));
    clock.textContent = "Time left: " + seconds + " s";
}

function updateClock(game) {
    const clock = document.getElementById("turn-clock");
    const left = game["time-left"];
    turnEnd = 0;
    clock.hidden = game.phase !== "investigation" || left == null;

    if (clock.hidden) return;

    if (left === "paused") {
        clock.textContent = "Investigating... Timer paused.";
    } else {
        turnEnd = Date.now() + left;
        showTime();
    }
}

setInterval(showTime, 250);

async function refreshGame() {
    const response = await fetch("/rooms/" + roomCode + "/game");
    const game = await response.json();
    updateClock(game);
    document.getElementById("game-case").textContent = game.case;
    document.getElementById("game-round").textContent = game.round;
    document.getElementById("game-phase").textContent =
        game.phase.toUpperCase();

    document.getElementById("turn-info").hidden =
        game.phase !== "investigation";
    document.getElementById("leave-game-button").hidden =
        game.phase === "finished";
    document.getElementById("game-turn").textContent = game["on-turn"];
    fillList("clue-list", game.clues);
    fillList("statement-list", game.statements);
    const cardResponse = await fetch("/card", {headers: {"X-Token": token}});
    const card = await cardResponse.json();
    document.getElementById("my-role").textContent = card.role;
    fillList("my-clues", card.clues);
    const myTurn = game["on-turn"] === card.name &&
        game.phase === "investigation" && game["time-left"] > 0;
    document.getElementById("turn-box").hidden = !myTurn;
    const inContradictions = game.phase === "contradictions";
    document.getElementById("contradiction-box").hidden = !inContradictions;
    if (inContradictions && !claimsLoaded) {
        claimsLoaded = true;
        loadClaims();
    }
    const inAnswers = game.phase === "answers";
    document.getElementById("answers-box").hidden = !inAnswers;
    if (inAnswers && !questionsLoaded) {
        questionsLoaded = true;
        loadQuestions();
    }
    if (game.phase === "finished" && !resultsLoaded) {
        resultsLoaded = true;
        document.getElementById("results-box").hidden = false;
        loadResults();
    }
}

async function sendTurn() {
    const text = document.getElementById("turn-text").value;
    const result = await postJson("/turn", {text: text});
    if (result.error) {
        document.getElementById("game-message").textContent = result.error;
    } else {
        document.getElementById("turn-text").value = "";
        document.getElementById("game-message").textContent = "";
        refreshGame();
    }
}

let claimsLoaded = false;

function fillSelect(id, options) {
    const select = document.getElementById(id);
    select.innerHTML = "";
    options.forEach((option) => {
        const item = document.createElement("option");
        item.value = option.value;
        item.textContent = option.label;
        select.appendChild(item);
    });
}

async function loadClaims() {
    const response = await fetch("/rooms/" + roomCode + "/case");
    const currentCase = await response.json();
    const claims = currentCase.claims || [];
    const options = claims.map((claim) => {
        return {value: claim.id, label: claim.person + ": " + claim.text};
    });
    fillSelect("first-claim", options);
    fillSelect("second-claim", options);
}

async function markContradiction() {
    const first = document.getElementById("first-claim").value;
    const second = document.getElementById("second-claim").value;
    const result = await postJson("/contradiction", {first: first, second: second});
    if (result.error) {
        document.getElementById("game-message").textContent = result.error;
    } else {
        document.getElementById("game-message").textContent = "Contradiction marked!";
    }
}

async function nextPhase() {
    const result = await postJson("/next-phase", {});
    if (result.error) {
        document.getElementById("game-message").textContent = result.error;
    } else {
        document.getElementById("game-message").textContent = "";
    }
}

let questionsLoaded = false;
let questions = [];

function optionLabel(currentCase, option) {
    const clueText = currentCase["clue-texts"][option];
    if (clueText) {
        return clueText;
    }
    const claim = currentCase.claims.find((claim) => claim.id === option);
    if (claim) {
        return claim.person + ": " + claim.text;
    }
    return option;
}

async function loadQuestions() {
    const response = await fetch("/rooms/" + roomCode + "/case");
    const currentCase = await response.json();
    questions = currentCase.questions;
    const box = document.getElementById("question-list");
    box.innerHTML = "";
    questions.forEach((question) => {
        const title = document.createElement("p");
        title.textContent = question.text;
        const select = document.createElement("select");
        select.id = "answer-" + question.id;
        box.appendChild(title);
        box.appendChild(select);
        const options = question.options.map((option) => {
            return {value: option, label: optionLabel(currentCase, option)};
        });
        fillSelect(select.id, options);
    });
}

async function sendAnswers() {
    const answers = {};
    questions.forEach((question) => {
        answers[question.id] = document.getElementById("answer-" + question.id).value;
    });
    const result = await postJson("/answers", answers);
    if (result.error) {
        document.getElementById("game-message").textContent = result.error;
    } else {
        document.getElementById("game-message").textContent = "Answers sent! Waiting for other players...";
    }
}

let resultsLoaded = false;

async function loadResults() {
    const response = await fetch("/rooms/" + roomCode + "/results");
    const results = await response.json();
    const lines = results.ranking.map((player) => {
        return player.place + ". " + player.name + " - " + player.score + " points";
    });
    fillList("ranking-list", lines);
    document.getElementById("explanation").textContent = results.explanation;
}

loadCases();

function setLoading(loading) {
    document.getElementById("loading-message").hidden = !loading;
    document.getElementById("create-button").disabled = loading;
    document.getElementById("join-button").disabled = loading;
    document.getElementById("case-list").disabled = loading;
    document.getElementById("host-name").disabled = loading;
}