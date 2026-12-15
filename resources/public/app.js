let token = "";
let roomCode = "";

async function postJson(url, data) {
    const response = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Token": token },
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
        document.getElementById("message").textContent = "You are in room " + roomCode;
    }
}

async function createRoom() {
    const name = document.getElementById("host-name").value;
    const caseId = Number(document.getElementById("case-list").value);
    const result = await postJson("/rooms", { name: name, case: caseId });
    enterRoom(result);
}

async function joinRoom() {
    const name = document.getElementById("player-name").value;
    const code = document.getElementById("room-code").value.toUpperCase();
    const result = await postJson("/rooms/" + code + "/join", { name: name });
    enterRoom(result);
}

loadCases();