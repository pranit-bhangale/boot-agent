package com.boot.mcp.shared.api;

import com.boot.mcp.shared.api.ConnectorException.ErrorCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Safe recursive-descent mathematical expression evaluator, contracts, and bounded in-memory history ledger
 * shared by Calculation MCP tools, resources, and prompts without external scripting/eval engines.
 */
public final class CalculationSupport {

    private static final int MAX_HISTORY = 25;
    private static final Deque<CalculationEntry> HISTORY = new ConcurrentLinkedDeque<>();

    private CalculationSupport() {
    }

    public static CalculationResult evaluateAndRecord(CalculationRequest request, String connectorId) {
        if (request == null || request.expression().isBlank()) {
            throw new ConnectorException(ErrorCode.VALIDATION_FAILED, connectorId, "expression is required.");
        }
        int precision = request.precision();
        double rawValue;
        try {
            rawValue = new ExpressionParser(request.expression()).parse();
        } catch (IllegalArgumentException ex) {
            throw new ConnectorException(ErrorCode.VALIDATION_FAILED, connectorId, ex.getMessage(), ex);
        }
        if (Double.isNaN(rawValue) || Double.isInfinite(rawValue)) {
            throw new ConnectorException(
                    ErrorCode.VALIDATION_FAILED,
                    connectorId,
                    "Calculation produced an undefined or infinite value."
            );
        }

        BigDecimal rounded = BigDecimal.valueOf(rawValue).setScale(precision, RoundingMode.HALF_UP);
        BigDecimal normalized = rounded.stripTrailingZeros();
        String formatted = normalized.toPlainString();

        CalculationEntry entry = CalculationEntry.builder()
                .expression(request.expression())
                .result(rounded.doubleValue())
                .formattedResult(formatted)
                .precision(precision)
                .computedAt(Instant.now())
                .build();
        recordHistory(entry);

        return CalculationResult.builder()
                .expression(entry.expression())
                .result(entry.result())
                .formattedResult(entry.formattedResult())
                .precision(entry.precision())
                .computedAt(entry.computedAt())
                .build();
    }

    private static void recordHistory(CalculationEntry entry) {
        HISTORY.addFirst(entry);
        while (HISTORY.size() > MAX_HISTORY) {
            HISTORY.pollLast();
        }
    }

    public static CalculationCatalog catalogSnapshot() {
        return CalculationCatalog.builder()
                .operators(List.of("+", "-", "*", "/", "%", "^"))
                .functions(List.of("sqrt(x)", "abs(x)", "round(x)", "floor(x)", "ceil(x)", "ln(x)", "log(x)", "sin(x)", "cos(x)", "tan(x)", "min(a,b)", "max(a,b)", "pow(a,b)"))
                .constants(List.of("pi", "e"))
                .recentCalculations(List.copyOf(HISTORY))
                .build();
    }

    @Builder
    public record CalculationRequest(
            @NotBlank @Size(max = 200) String expression,
            @Min(0) @Max(10) Integer precision
    ) {
        public CalculationRequest {
            expression = expression != null ? expression.trim() : "";
            precision = precision == null ? 4 : Math.clamp(precision, 0, 10);
        }
    }

    @Builder
    public record CalculationResult(
            String expression,
            double result,
            String formattedResult,
            int precision,
            Instant computedAt
    ) {
    }

    @Builder
    public record CalculationEntry(
            String expression,
            double result,
            String formattedResult,
            int precision,
            Instant computedAt
    ) {
    }

    @Builder
    public record CalculationCatalogQuery(@Size(max = 32) String filter) {
    }

    @Builder
    public record CalculationCatalog(
            List<String> operators,
            List<String> functions,
            List<String> constants,
            List<CalculationEntry> recentCalculations
    ) {
        public CalculationCatalog {
            operators = operators != null ? List.copyOf(operators) : List.of();
            functions = functions != null ? List.copyOf(functions) : List.of();
            constants = constants != null ? List.copyOf(constants) : List.of();
            recentCalculations = recentCalculations != null ? List.copyOf(recentCalculations) : List.of();
        }
    }

    @Builder
    public record CalculationPromptArgs(
            @NotBlank @Size(max = 200) String expression,
            @Size(max = 4) String precision
    ) {
        public CalculationPromptArgs {
            expression = expression != null ? expression.trim() : "";
            precision = (precision == null || precision.isBlank()) ? "4" : precision.trim();
        }
    }

    private static final class ExpressionParser {
        private final String input;
        private int pos = -1;
        private int ch;

        private ExpressionParser(String input) {
            this.input = input;
            nextChar();
        }

        private void nextChar() {
            this.pos++;
            this.ch = this.pos < this.input.length() ? this.input.charAt(this.pos) : -1;
        }

        private static double resolveConstant(String name) {
            return switch (name) {
                case "pi" -> Math.PI;
                case "e" -> Math.E;
                default -> throw new IllegalArgumentException("Unknown constant: " + name);
            };
        }

        private static double applyFunction(String name, List<Double> args) {
            return switch (name) {
                case "sqrt" -> requireOne(name, args, Math::sqrt);
                case "abs" -> requireOne(name, args, Math::abs);
                case "round" -> requireOne(name, args, Math::rint);
                case "floor" -> requireOne(name, args, Math::floor);
                case "ceil" -> requireOne(name, args, Math::ceil);
                case "ln" -> requireOne(name, args, Math::log);
                case "log" -> requireOne(name, args, Math::log10);
                case "sin" -> requireOne(name, args, Math::sin);
                case "cos" -> requireOne(name, args, Math::cos);
                case "tan" -> requireOne(name, args, Math::tan);
                case "min" -> requireTwo(name, args, Math::min);
                case "max" -> requireTwo(name, args, Math::max);
                case "pow" -> requireTwo(name, args, Math::pow);
                default -> throw new IllegalArgumentException("Unsupported function: " + name);
            };
        }

        private static double requireOne(String name, List<Double> args, java.util.function.DoubleUnaryOperator fn) {
            if (args.size() != 1) throw new IllegalArgumentException(name + " expects 1 argument.");
            return fn.applyAsDouble(args.getFirst());
        }

        private static double requireTwo(String name, List<Double> args, java.util.function.DoubleBinaryOperator fn) {
            if (args.size() != 2) throw new IllegalArgumentException(name + " expects 2 arguments.");
            return fn.applyAsDouble(args.get(0), args.get(1));
        }

        private boolean eat(int charToEat) {
            while (this.ch == ' ') nextChar();
            if (this.ch == charToEat) {
                nextChar();
                return true;
            }
            return false;
        }

        private double parse() {
            double x = parseExpression();
            while (this.ch == ' ') nextChar();
            if (this.pos < this.input.length()) {
                throw new IllegalArgumentException("Unexpected character at position %d: '%c'".formatted(this.pos, (char) this.ch));
            }
            return x;
        }

        private double parseExpression() {
            double x = parseTerm();
            for (; ; ) {
                if (eat('+')) x += parseTerm();
                else if (eat('-')) x -= parseTerm();
                else return x;
            }
        }

        private double parseTerm() {
            double x = parsePower();
            for (; ; ) {
                if (eat('*')) x *= parsePower();
                else if (eat('/')) {
                    double d = parsePower();
                    if (d == 0.0) throw new IllegalArgumentException("Division by zero is not allowed.");
                    x /= d;
                } else if (eat('%')) {
                    double d = parsePower();
                    if (d == 0.0) throw new IllegalArgumentException("Modulo by zero is not allowed.");
                    x %= d;
                } else return x;
            }
        }

        private double parsePower() {
            double base = parseFactor();
            if (eat('^')) {
                return Math.pow(base, parsePower());
            }
            return base;
        }

        private double parseFactor() {
            if (eat('+')) return parseFactor();
            if (eat('-')) return -parseFactor();

            double x;
            int startPos = this.pos;
            if (eat('(')) {
                x = parseExpression();
                if (!eat(')')) {
                    throw new IllegalArgumentException("Missing closing parenthesis.");
                }
            } else if ((this.ch >= '0' && this.ch <= '9') || this.ch == '.') {
                while ((this.ch >= '0' && this.ch <= '9') || this.ch == '.') nextChar();
                x = Double.parseDouble(this.input.substring(startPos, this.pos));
            } else if (Character.isLetter(this.ch)) {
                while (Character.isLetterOrDigit(this.ch) || this.ch == '_') nextChar();
                String ident = this.input.substring(startPos, this.pos).toLowerCase(Locale.ROOT);
                if (eat('(')) {
                    List<Double> args = new ArrayList<>();
                    args.add(parseExpression());
                    while (eat(',')) {
                        args.add(parseExpression());
                    }
                    if (!eat(')')) {
                        throw new IllegalArgumentException("Missing ')' after function " + ident);
                    }
                    x = applyFunction(ident, args);
                } else {
                    x = resolveConstant(ident);
                }
            } else {
                throw new IllegalArgumentException("Unexpected token at position " + this.pos);
            }
            return x;
        }
    }
}
