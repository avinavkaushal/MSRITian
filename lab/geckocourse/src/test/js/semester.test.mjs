import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { runInNewContext } from "node:vm";

const parser = readFileSync(new URL("../../main/assets/extension/parse.js", import.meta.url), "utf8");
const semester = runInNewContext(parser + "\nsuggestedSemester");
test("explicit current semester wins even during a term transition", () => {
  const transition = new Date(2026, 6, 12);
  assert.equal(semester("Current semester: 4\nStudent Ref: 1MS24ZZ000", transition), 4);
  assert.equal(semester("Semester: 04\nSemester: 4", transition), 4);
  assert.equal(semester("Semester: 3\nCurrent semester: 4\n1MS24ZZ000", new Date(2026, 10, 1)), 0);
  assert.equal(semester("Semester: 13\n1MS24ZZ000", new Date(2026, 10, 1)), 0);
  assert.equal(semester("Semester: 4 courses", transition), 0);
  assert.equal(semester("Ref 1MS24ZZ000", new Date(2026, 8, 15)), 0);
  assert.equal(semester("Ref 1MS24ZZ000\nAcademic Year 2026-2027", new Date(2026, 10, 15)), 0);
});
