const messages = document.querySelector("#messages");
const form = document.querySelector("#chat-form");
const question = document.querySelector("#question");
const send = document.querySelector("#send");
const signin = document.querySelector("#signin");
const statusLine = document.querySelector("#status");
const draftPanel = document.querySelector("#draft");
const draftDetails = document.querySelector("#draft-details");
const confirmButton = document.querySelector("#confirm");
const token = sessionStorage.getItem("token");
let conversationId = null;
let appointment = null;
let busy = false;

function updateControls() {
  question.disabled = !token || busy || !signin.hidden;
  send.disabled = question.disabled;
  confirmButton.disabled = question.disabled;
}

function addMessage(role, content) {
  const item = document.createElement("p");
  item.className = "message " + role;
  item.textContent = content;
  messages.append(item);
  messages.scrollTop = messages.scrollHeight;
}

function showAppointment(draft) {
  appointment = draft;
  draftPanel.hidden = !draft;
  draftDetails.textContent = draft
    ? draft.shopName + " · " + draft.visitAt.replace("T", " ").slice(0, 16) + "（北京时间）"
    : "";
}

async function post(path, body) {
  const response = await fetch("/api/assistant/" + path, {
    method: "POST",
    headers: { "Content-Type": "application/json", "Authorization": token },
    signal: AbortSignal.timeout(55000),
    body: JSON.stringify(body),
  });
  const payload = await response.json().catch(() => ({}));
  if (response.status === 401) {
    signin.hidden = false;
    showAppointment(null);
  }
  if (!response.ok) {
    const error = new Error(typeof payload.detail === "string"
      ? payload.detail : "智能客服暂时不可用，请稍后重试。");
    error.status = response.status;
    throw error;
  }
  return payload;
}

async function work(label, action) {
  if (busy) return;
  busy = true;
  updateControls();
  statusLine.textContent = label;
  try {
    await action();
    statusLine.textContent = "";
  } catch (error) {
    statusLine.textContent = error.status ? error.message : "连接失败，请稍后重试。";
  } finally {
    busy = false;
    updateControls();
  }
}

form.addEventListener("submit", event => {
  event.preventDefault();
  const text = question.value.trim();
  if (!text) return;
  void work("正在查询…", async () => {
    const result = await post("chat", {message: text, conversation_id: conversationId});
    conversationId = result.conversation_id;
    addMessage("user", text);
    addMessage("assistant", result.answer);
    question.value = "";
    showAppointment(result.appointment);
  });
});

confirmButton.addEventListener("click", () => {
  if (!appointment) return;
  void work("正在提交预约…", async () => {
    try {
      const result = await post("appointments/confirm", {
        conversation_id: conversationId,
        request_id: appointment.requestId,
      });
      showAppointment(null);
      addMessage("assistant", "预约已登记，等待处理。预约编号 " + result.id + "。");
    } catch (error) {
      if (error.status === 409 && error.message.includes("草稿已失效")) {
        showAppointment(null);
      }
      throw error;
    }
  });
});

signin.hidden = Boolean(token);
updateControls();
