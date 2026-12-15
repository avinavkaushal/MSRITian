const marks = Array.from(document.querySelectorAll("td"), cell =>
  cell.textContent.trim() === "" ? null : Number(cell.textContent)
);
browser.runtime.sendNativeMessage("fixture", { marks: JSON.stringify(marks) });
