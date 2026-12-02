/**
 * Safe recursive-descent mathematical expression evaluator & formatter.
 * Zero eval() / Function() usage. Supports Unitto-style scientific functions,
 * DEG/RAD angle modes, factorials, implicit multiplication, fractions,
 * and Western / Indian / Space number grouping.
 */

const CONSTANTS = {
  pi: Math.PI,
  "π": Math.PI,
  e: Math.E
};

const FUNCTIONS = new Set([
  "sin", "cos", "tan",
  "asin", "acos", "atan",
  "sinh", "cosh", "tanh",
  "sqrt", "cbrt", "ln", "log",
  "abs", "exp", "floor", "ceil", "round"
]);

export function factorial(n) {
  if (!Number.isFinite(n) || n < 0 || Math.floor(n) !== n) {
    throw new Error("Factorial requires a non-negative integer");
  }
  if (n > 170) throw new Error("Overflow");
  let acc = 1;
  for (let i = 2; i <= n; i++) acc *= i;
  return acc;
}

export function tokenizeExpression(raw) {
  const input = String(raw || "")
    .replaceAll("×", "*")
    .replaceAll("÷", "/")
    .replaceAll("−", "-")
    .replaceAll("√", "sqrt")
    .replaceAll(",", "")
    .replaceAll(" ", "");

  const tokens = [];
  let i = 0;
  while (i < input.length) {
    const ch = input[i];
    if (/[0-9.]/.test(ch)) {
      let num = "";
      let dotCount = 0;
      while (i < input.length && /[0-9.]/.test(input[i])) {
        if (input[i] === ".") dotCount++;
        if (dotCount > 1) throw new Error("Invalid number format");
        num += input[i++];
      }
      // Scientific notation e.g. 1.5e-4 or 2E6
      if (i < input.length && (input[i] === "e" || input[i] === "E") && (i + 1 < input.length && /[0-9+-]/.test(input[i + 1]))) {
        num += input[i++];
        if (input[i] === "+" || input[i] === "-") num += input[i++];
        let expDigits = 0;
        while (i < input.length && /[0-9]/.test(input[i])) {
          num += input[i++];
          expDigits++;
        }
        if (expDigits === 0) throw new Error("Invalid exponent");
      }
      const parsed = Number(num);
      if (Number.isNaN(parsed)) throw new Error("Invalid number");
      tokens.push({ type: "number", value: parsed });
      continue;
    }

    if (ch === "π") {
      tokens.push({ type: "const", value: "π" });
      i++;
      continue;
    }

    if (/[a-zA-Z]/.test(ch)) {
      let ident = "";
      while (i < input.length && /[a-zA-Z]/.test(input[i])) {
        ident += input[i++];
      }
      const lower = ident.toLowerCase();
      if (FUNCTIONS.has(lower)) {
        tokens.push({ type: "func", value: lower });
      } else if (lower in CONSTANTS) {
        tokens.push({ type: "const", value: lower });
      } else {
        throw new Error(`Unknown symbol: ${ident}`);
      }
      continue;
    }

    if ("+-*/^()%!".includes(ch)) {
      tokens.push({ type: "op", value: ch });
      i++;
      continue;
    }

    throw new Error(`Unexpected character: ${ch}`);
  }

  // Insert implicit multiplication tokens where mathematically natural:
  // e.g. 2π, 2(3+4), (2)(3), 3sin(30), π(2), 5!2
  const expanded = [];
  for (let idx = 0; idx < tokens.length; idx++) {
    const curr = tokens[idx];
    const prev = expanded[expanded.length - 1];
    if (prev) {
      const prevEndsValue =
        prev.type === "number" ||
        prev.type === "const" ||
        (prev.type === "op" && (prev.value === ")" || prev.value === "!" || prev.value === "%"));
      const currStartsValue =
        curr.type === "number" ||
        curr.type === "const" ||
        curr.type === "func" ||
        (curr.type === "op" && curr.value === "(");
      if (prevEndsValue && currStartsValue) {
        expanded.push({ type: "op", value: "*" });
      }
    }
    expanded.push(curr);
  }
  return expanded;
}

export function evaluateExpression(raw, { angleMode = "DEG", autoCloseParens = true } = {}) {
  const trimmed = String(raw || "").trim();
  if (!trimmed) return { ok: false, error: "" };

  let expression = trimmed;
  if (autoCloseParens) {
    let open = 0;
    for (const ch of expression) {
      if (ch === "(") open++;
      else if (ch === ")") open--;
    }
    if (open > 0) {
      expression += ")".repeat(open);
    }
  }

  try {
    const tokens = tokenizeExpression(expression);
    if (tokens.length === 0) return { ok: false, error: "" };

    let pos = 0;
    const peek = () => tokens[pos] || null;
    const consume = () => tokens[pos++];

    function parseExpr() {
      let left = parseTerm();
      while (peek()?.type === "op" && (peek().value === "+" || peek().value === "-")) {
        const op = consume().value;
        const right = parseTerm();
        left = op === "+" ? left + right : left - right;
      }
      return left;
    }

    function parseTerm() {
      let left = parsePower();
      while (peek()?.type === "op" && (peek().value === "*" || peek().value === "/")) {
        const op = consume().value;
        const right = parsePower();
        if (op === "/") {
          if (right === 0) throw new Error("Division by zero");
          left = left / right;
        } else {
          left = left * right;
        }
      }
      return left;
    }

    function parsePower() {
      const base = parseUnary();
      if (peek()?.type === "op" && peek().value === "^") {
        consume();
        const exp = parsePower(); // right-associative
        return Math.pow(base, exp);
      }
      return base;
    }

    function parseUnary() {
      if (peek()?.type === "op" && (peek().value === "+" || peek().value === "-")) {
        const op = consume().value;
        const val = parseUnary();
        return op === "-" ? -val : val;
      }
      return parsePostfix();
    }

    function parsePostfix() {
      let val = parsePrimary();
      while (peek()?.type === "op" && (peek().value === "!" || peek().value === "%")) {
        const op = consume().value;
        if (op === "!") {
          val = factorial(val);
        } else {
          val = val / 100;
        }
      }
      return val;
    }

    function parsePrimary() {
      const tok = peek();
      if (!tok) throw new Error("Incomplete expression");

      if (tok.type === "number") {
        consume();
        return tok.value;
      }
      if (tok.type === "const") {
        consume();
        return CONSTANTS[tok.value];
      }
      if (tok.type === "func") {
        const fn = consume().value;
        let arg;
        if (peek()?.type === "op" && peek().value === "(") {
          consume();
          arg = parseExpr();
          if (peek()?.type !== "op" || peek().value !== ")") {
            throw new Error("Missing closing parenthesis");
          }
          consume();
        } else {
          arg = parseUnary();
        }
        return applyMathFunction(fn, arg, angleMode);
      }
      if (tok.type === "op" && tok.value === "(") {
        consume();
        const val = parseExpr();
        if (peek()?.type !== "op" || peek().value !== ")") {
          throw new Error("Missing closing parenthesis");
        }
        consume();
        return val;
      }

      throw new Error("Syntax error");
    }

    const rawResult = parseExpr();
    if (pos < tokens.length) {
      throw new Error("Unexpected token");
    }
    if (!Number.isFinite(rawResult)) {
      throw new Error("Math error");
    }

    // Eliminate minor IEEE-754 noise such as sin(30°) = 0.49999999999999994
    const clean = Math.abs(rawResult) < 1e-13 ? 0 : Number(rawResult.toPrecision(14));
    return {
      ok: true,
      value: clean,
      fraction: toSimpleFraction(clean)
    };
  } catch (err) {
    return { ok: false, error: err.message || "Error" };
  }
}

function applyMathFunction(fn, arg, angleMode) {
  const toRad = (deg) => (deg * Math.PI) / 180;
  const fromRad = (rad) => (rad * 180) / Math.PI;
  const isDeg = angleMode === "DEG";

  switch (fn) {
    case "sin":
      return Math.sin(isDeg ? toRad(arg) : arg);
    case "cos":
      return Math.cos(isDeg ? toRad(arg) : arg);
    case "tan": {
      if (isDeg && Math.abs(((arg % 180) + 180) % 180 - 90) < 1e-12) {
        throw new Error("Undefined");
      }
      return Math.tan(isDeg ? toRad(arg) : arg);
    }
    case "asin": {
      if (arg < -1 || arg > 1) throw new Error("Domain error");
      const r = Math.asin(arg);
      return isDeg ? fromRad(r) : r;
    }
    case "acos": {
      if (arg < -1 || arg > 1) throw new Error("Domain error");
      const r = Math.acos(arg);
      return isDeg ? fromRad(r) : r;
    }
    case "atan": {
      const r = Math.atan(arg);
      return isDeg ? fromRad(r) : r;
    }
    case "sinh":
      return Math.sinh(arg);
    case "cosh":
      return Math.cosh(arg);
    case "tanh":
      return Math.tanh(arg);
    case "sqrt":
      if (arg < 0) throw new Error("Domain error");
      return Math.sqrt(arg);
    case "cbrt":
      return Math.cbrt(arg);
    case "ln":
      if (arg <= 0) throw new Error("Domain error");
      return Math.log(arg);
    case "log":
      if (arg <= 0) throw new Error("Domain error");
      return Math.log10(arg);
    case "abs":
      return Math.abs(arg);
    case "exp":
      return Math.exp(arg);
    case "floor":
      return Math.floor(arg);
    case "ceil":
      return Math.ceil(arg);
    case "round":
      return Math.round(arg);
    default:
      throw new Error("Unsupported function");
  }
}

export function toSimpleFraction(value, maxDenom = 10000) {
  if (!Number.isFinite(value) || Math.floor(value) === value || Math.abs(value) > 10000) {
    return null;
  }
  const sign = value < 0 ? -1 : 1;
  const x = Math.abs(value);
  let h1 = 1, h2 = 0, k1 = 0, k2 = 1;
  let b = x;
  for (let i = 0; i < 18; i++) {
    const a = Math.floor(b);
    const auxH = a * h1 + h2;
    const auxK = a * k1 + k2;
    if (auxK > maxDenom) break;
    h2 = h1; h1 = auxH;
    k2 = k1; k1 = auxK;
    if (Math.abs(x - h1 / k1) < 1e-10) break;
    const rem = b - a;
    if (rem < 1e-12) break;
    b = 1 / rem;
  }
  if (k1 <= 1 || Math.abs(x - h1 / k1) > 1e-9) return null;
  return `${sign < 0 ? "-" : ""}${h1}/${k1}`;
}

export function formatCalculatorNumber(num, { grouping = "western", precision = 10 } = {}) {
  if (!Number.isFinite(num)) return "Error";
  if (num === 0) return "0";
  const abs = Math.abs(num);
  if (abs >= 1e12 || (abs > 0 && abs < 1e-8)) {
    return num.toExponential(Math.min(precision, 8)).replace(/\.?0+e/, "e");
  }
  const rounded = Number(num.toFixed(precision));
  const [intPart, decPart] = String(rounded).split(".");
  const sign = intPart.startsWith("-") ? "-" : "";
  const digits = intPart.replace("-", "");

  let grouped = digits;
  if (grouping === "indian") {
    if (digits.length > 3) {
      const last3 = digits.slice(-3);
      const rest = digits.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ",");
      grouped = `${rest},${last3}`;
    }
  } else if (grouping === "space") {
    grouped = digits.replace(/\B(?=(\d{3})+(?!\d))/g, " ");
  } else if (grouping === "western") {
    grouped = digits.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  }

  return decPart ? `${sign}${grouped}.${decPart}` : `${sign}${grouped}`;
}
