const dialog = document.querySelector("dialog");
for (const link of document.querySelectorAll("[data-install]")) {
  link.addEventListener("click", (event) => {
    if (!dialog.showModal) return;
    event.preventDefault();
    dialog.showModal();
  });
}
dialog.addEventListener("click", (event) => {
  if (event.target !== dialog) return;
  const rect = dialog.getBoundingClientRect();
  if (event.clientX < rect.left || event.clientX > rect.right ||
      event.clientY < rect.top || event.clientY > rect.bottom) dialog.close();
});

// Local demonstration only. No links or device credentials leave the page.
const simulator = document.querySelector(".simulator");
const steps = document.querySelectorAll(".clicks li");
const pointers = document.querySelectorAll(".mark g");
const start = simulator.querySelector(".start");
const send = simulator.querySelector(".send");
const formats = simulator.querySelector(".formats");
const finish = simulator.querySelector(".finish");
const stages = [start, send, formats, finish];

function showStage(stage, moveFocus = true) {
  const current = stages.indexOf(stage);
  for (const panel of stages) panel.hidden = panel !== stage;
  steps.forEach((step, index) => {
    step.classList.toggle("done", index < current);
    pointers[index].classList.toggle("pending", index >= current);
    pointers[index].classList.toggle("placed", index < current);
    if (index === current) step.setAttribute("aria-current", "step");
    else step.removeAttribute("aria-current");
  });
  if (moveFocus) {
    const target = stage.querySelector("button") || stage;
    target.focus({ preventScroll: true });
  }
}

start.addEventListener("contextmenu", (event) => {
  event.preventDefault();
  showStage(send);
});
start.addEventListener("click", () => showStage(send));
send.addEventListener("click", () => showStage(formats));
for (const button of formats.querySelectorAll("button")) {
  button.addEventListener("click", () => {
    finish.querySelector(".result").textContent = button.dataset.format === "mp3"
      ? "MP3 ready to play offline" : "Video ready to watch offline";
    showStage(finish);
  });
}
finish.querySelector(".replay").addEventListener("click", () => showStage(start));
simulator.addEventListener("keydown", (event) => {
  if (event.key === "Escape") showStage(start);
});
simulator.hidden = false;
document.querySelector(".guide p").textContent = "Each click adds a cursor to our logo.";
showStage(start, false);
