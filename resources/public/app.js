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
        refreshRoom();
        setInterval(refreshRoom, 2000);
    }
}

async function refreshRoom() {
    const response = await fetch("/rooms/" + roomCode);
    const room = await response.json();
    document.getElementById("room-case").textContent = room.case;
    const list = document.getElementById("player-list");
    list.innerHTML = "";
    room.players.forEach((name) => {
        const item = document.createElement("li");
        item.textContent = name;
        list.appendChild(item);
    });
    if (room.status === "playing") {
        document.getElementById("room-message").textContent = "The game has started!";
    }
}

async function startGame() {
    const result = await postJson("/start", {});
    if (result.error) {
        document.getElementById("room-message").textContent = result.error;
    }
}

async function createRoom() {
    const name = document.getElementById("host-name").value;
    const caseId = Number(document.getElementById("case-list").value);
    const result = await postJson("/rooms", {name: name, case: caseId});
    enterRoom(result);
}

async function joinRoom() {
    const name = document.getElementById("player-name").value;
    const code = document.getElementById("room-code").value.toUpperCase();
    const result = await postJson("/rooms/" + code + "/join", {name: name});
    enterRoom(result);
}

loadCases();