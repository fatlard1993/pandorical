package justfatlard.pandorical.client.ambience;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The little arithmetic a strand's amount is written in, so a pack can say when it sounds:
 * {@code outdoors * daylight * (forest + jungle * 1.5) * (dawn ? 14 : 5)}.
 *
 * <p>Numbers and the surroundings' names; {@code + - * /}; comparisons and {@code && || !}, each
 * true as 1 and false as 0; {@code a ? b : c}; {@code clamp(x)} to 0..1, {@code clamp(x, lo, hi)},
 * {@code min}, {@code max}, {@code abs}; and {@code biome("#c:is_forest")}, {@code block("#minecraft:leaves")},
 * {@code dimension("minecraft:the_end")}, {@code holding("minecraft:torch")} and
 * {@code wearing("#minecraft:head_armor")} and {@code rain_on("#minecraft:leaves")} (the share of
 * the open-topped columns around with that on top), {@code standing_on("#minecraft:ice")},
 * {@code vehicle("minecraft:minecart")} and {@code value("mod:name")} (a number the server sent,
 * 0 until it does) for anything the names do not cover. A name the
 * surroundings do not have is refused when the strand loads, not when it would play.
 */
public final class Expression {
    @FunctionalInterface
    private interface Node {
        double at(Surroundings s);
    }

    private final Node root;
    private final String source;

    private Expression(Node root, String source) {
        this.root = root;
        this.source = source;
    }

    public double at(Surroundings s) {
        return root.at(s);
    }

    @Override
    public String toString() {
        return source;
    }

    public static Expression parse(String source) {
        Parser parser = new Parser(source);
        Node node = parser.ternary();
        parser.skipSpace();
        if (parser.pos < source.length()) throw parser.error("unexpected '" + source.charAt(parser.pos) + "'");
        return new Expression(node, source);
    }

    private static final class Parser {
        final String text;
        int pos;

        Parser(String text) {
            this.text = text;
        }

        IllegalArgumentException error(String why) {
            return new IllegalArgumentException(why + " at " + pos + " in \"" + text + "\"");
        }

        void skipSpace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
        }

        boolean eat(String token) {
            skipSpace();
            if (text.startsWith(token, pos)) {
                pos += token.length();
                return true;
            }
            return false;
        }

        void expect(String token) {
            if (!eat(token)) throw error("expected '" + token + "'");
        }

        Node ternary() {
            Node test = or();
            if (!eat("?")) return test;
            Node yes = ternary();
            expect(":");
            Node no = ternary();
            return s -> test.at(s) != 0 ? yes.at(s) : no.at(s);
        }

        Node or() {
            Node left = and();
            while (eat("||")) {
                Node a = left, b = and();
                left = s -> a.at(s) != 0 || b.at(s) != 0 ? 1 : 0;
            }
            return left;
        }

        Node and() {
            Node left = comparison();
            while (eat("&&")) {
                Node a = left, b = comparison();
                left = s -> a.at(s) != 0 && b.at(s) != 0 ? 1 : 0;
            }
            return left;
        }

        Node comparison() {
            Node left = sum();
            while (true) {
                Node a = left;
                if (eat("<=")) { Node b = sum(); left = s -> a.at(s) <= b.at(s) ? 1 : 0; }
                else if (eat(">=")) { Node b = sum(); left = s -> a.at(s) >= b.at(s) ? 1 : 0; }
                else if (eat("==")) { Node b = sum(); left = s -> a.at(s) == b.at(s) ? 1 : 0; }
                else if (eat("!=")) { Node b = sum(); left = s -> a.at(s) != b.at(s) ? 1 : 0; }
                else if (eat("<")) { Node b = sum(); left = s -> a.at(s) < b.at(s) ? 1 : 0; }
                else if (eat(">")) { Node b = sum(); left = s -> a.at(s) > b.at(s) ? 1 : 0; }
                else return left;
            }
        }

        Node sum() {
            Node left = product();
            while (true) {
                Node a = left;
                if (eat("+")) { Node b = product(); left = s -> a.at(s) + b.at(s); }
                else if (eat("-")) { Node b = product(); left = s -> a.at(s) - b.at(s); }
                else return left;
            }
        }

        Node product() {
            Node left = unary();
            while (true) {
                Node a = left;
                if (eat("*")) { Node b = unary(); left = s -> a.at(s) * b.at(s); }
                else if (eat("/")) { Node b = unary(); left = s -> { double d = b.at(s); return d == 0 ? 0 : a.at(s) / d; }; }
                else return left;
            }
        }

        Node unary() {
            if (eat("-")) { Node a = unary(); return s -> -a.at(s); }
            if (eat("!")) { Node a = unary(); return s -> a.at(s) == 0 ? 1 : 0; }
            return primary();
        }

        Node primary() {
            skipSpace();
            if (eat("(")) {
                Node inner = ternary();
                expect(")");
                return inner;
            }
            if (pos >= text.length()) throw error("expected a value");
            char c = text.charAt(pos);
            if (Character.isDigit(c) || c == '.') {
                int start = pos;
                while (pos < text.length() && (Character.isDigit(text.charAt(pos)) || text.charAt(pos) == '.')) pos++;
                double value = Double.parseDouble(text.substring(start, pos));
                return s -> value;
            }
            if (!Character.isLetter(c)) throw error("unexpected '" + c + "'");
            int start = pos;
            while (pos < text.length() && (Character.isLetterOrDigit(text.charAt(pos)) || text.charAt(pos) == '_')) pos++;
            String name = text.substring(start, pos);
            if (eat("(")) return call(name);
            if (!Surroundings.NAMES.contains(name)) throw error("no such name as '" + name + "'; there are " + Surroundings.NAMES);
            return s -> s.get(name);
        }

        Node call(String name) {
            if (Set.of("biome", "block", "dimension", "holding", "wearing", "rain_on", "standing_on", "vehicle", "value", "near", "entity", "count", "structure", "framed", "approach", "place").contains(name)) {
                String argument = string();
                expect(")");
                return switch (name) {
                    case "biome" -> s -> s.biome(argument);
                    case "block" -> s -> s.block(argument);
                    case "holding" -> s -> s.holding(argument);
                    case "rain_on" -> s -> s.rainOn(argument);
                    case "standing_on" -> s -> s.standingOn(argument);
                    case "vehicle" -> s -> s.vehicle(argument);
                    case "value" -> s -> Ambience.sent(argument);
                    case "near" -> s -> s.near(argument);
                    case "entity" -> s -> s.entity(argument);
                    case "count" -> s -> s.count(argument);
                    case "framed" -> s -> s.framed(argument);
                    case "approach" -> s -> Ambience.sent("approach:" + argument);
                    case "place" -> {
                        if (!Surroundings.PLACES.contains(argument)) throw new IllegalArgumentException("place(\"" + argument + "\") is none of " + Surroundings.PLACES);
                        yield s -> s.place(argument);
                    }
                    case "structure" -> s -> Ambience.sent("structure:" + argument);
                    case "wearing" -> s -> s.wearing(argument);
                    default -> s -> s.dimension(argument);
                };
            }
            List<Node> args = new ArrayList<>();
            if (!eat(")")) {
                do args.add(ternary()); while (eat(","));
                expect(")");
            }
            return switch (name + "/" + args.size()) {
                case "clamp/1" -> { Node a = args.get(0); yield s -> Math.clamp(a.at(s), 0.0, 1.0); }
                case "clamp/3" -> { Node a = args.get(0), lo = args.get(1), hi = args.get(2);
                    yield s -> Math.max(lo.at(s), Math.min(hi.at(s), a.at(s))); }
                case "min/2" -> { Node a = args.get(0), b = args.get(1); yield s -> Math.min(a.at(s), b.at(s)); }
                case "max/2" -> { Node a = args.get(0), b = args.get(1); yield s -> Math.max(a.at(s), b.at(s)); }
                case "abs/1" -> { Node a = args.get(0); yield s -> Math.abs(a.at(s)); }
                default -> throw error("no function " + name + " taking " + args.size());
            };
        }

        String string() {
            skipSpace();
            if (pos >= text.length() || text.charAt(pos) != '"') throw error("expected a quoted name");
            int end = text.indexOf('"', pos + 1);
            if (end < 0) throw error("unclosed quote");
            String value = text.substring(pos + 1, end);
            pos = end + 1;
            return value;
        }
    }
}
