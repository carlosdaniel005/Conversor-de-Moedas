package org.example;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
import java.text.NumberFormat;
import java.util.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class Main {

    // ---------- Serviço simples de conversão usando a API Frankfurter ----------
    static class CurrencyConverterService {
        private static final String API_BASE = "https://api.frankfurter.dev/v1";
        private final HttpClient http = HttpClient.newHttpClient();
        private Map<String, String> supported; // código -> nome

        public Map<String, String> getSupportedCurrencies() {
            if (supported != null) return supported;
            try {
                HttpRequest req = HttpRequest.newBuilder(
                                URI.create(API_BASE + "/currencies"))
                        .GET().build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
                Map<String, String> map = new TreeMap<>();
                for (String key : json.keySet()) {
                    map.put(key, json.get(key).getAsString());
                }
                supported = map;
                return supported;
            } catch (Exception e) {
                // Se falhar, retorna um conjunto mínimo para não travar o app
                supported = new TreeMap<>();
                supported.put("USD", "US Dollar");
                supported.put("EUR", "Euro");
                supported.put("BRL", "Brazilian Real");
                supported.put("GBP", "British Pound");
                supported.put("JPY", "Japanese Yen");
                supported.put("ARS", "Argentine Peso");
                return supported;
            }
        }

        public ConversionResult convert(String from, String to, double amount)
                throws IOException, InterruptedException {
            if (from.equalsIgnoreCase(to)) {
                return new ConversionResult(from.toUpperCase(), to.toUpperCase(), amount, 1.0, amount, todayIso());
            }
            String url = API_BASE + "/latest?base=" +
                    URLEncoder.encode(from, StandardCharsets.UTF_8) +
                    "&symbols=" + URLEncoder.encode(to, StandardCharsets.UTF_8);

            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());

            if (resp.statusCode() != 200) {
                throw new IOException("Falha HTTP " + resp.statusCode() + " ao consultar taxas.");
            }

            JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
            String date = json.get("date").getAsString();
            JsonObject rates = json.getAsJsonObject("rates");
            if (!rates.has(to.toUpperCase())) {
                throw new IOException("Par inválido: não há taxa para " + to.toUpperCase());
            }
            double rate = rates.get(to.toUpperCase()).getAsDouble();
            double converted = amount * rate;
            return new ConversionResult(from.toUpperCase(), to.toUpperCase(), amount, rate, converted, date);
        }

        private static String todayIso() {
            return java.time.LocalDate.now().toString();
        }
    }

    // ---------- DTO do resultado ----------
    static class ConversionResult {
        final String from, to, date;
        final double amount, rate, result;

        ConversionResult(String from, String to, double amount, double rate, double result, String date) {
            this.from = from; this.to = to; this.amount = amount; this.rate = rate; this.result = result; this.date = date;
        }

        @Override public String toString() {
            NumberFormat nf = NumberFormat.getNumberInstance(new Locale("pt", "BR"));
            nf.setMaximumFractionDigits(6);
            String a = nf.format(amount);
            String r = nf.format(rate);
            String v = nf.format(result);
            return String.format("%s %s = %s %s (taxa: %s em %s)", a, from, v, to, r, date);
        }
    }

    // ---------- Aplicação Console ----------
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        CurrencyConverterService service = new CurrencyConverterService();

        Map<Integer, String[]> opcoes = new LinkedHashMap<>();
        opcoes.put(1, new String[]{"USD", "BRL"});
        opcoes.put(2, new String[]{"BRL", "USD"});
        opcoes.put(3, new String[]{"EUR", "BRL"});
        opcoes.put(4, new String[]{"BRL", "EUR"});
        opcoes.put(5, new String[]{"USD", "EUR"});
        opcoes.put(6, new String[]{"EUR", "USD"});
        // 7 = Par personalizado

        System.out.println("=== CONVERSOR DE MOEDAS ===");
        System.out.println("Fonte de dados: Frankfurter (ECB) – sem API key.\n");

        while (true) {
            try {
                // MENU
                System.out.println("Escolha uma opção:");
                for (Map.Entry<Integer, String[]> e : opcoes.entrySet()) {
                    System.out.printf("%d) %s -> %s%n", e.getKey(), e.getValue()[0], e.getValue()[1]);
                }
                System.out.println("7) Escolher moedas (personalizado)");
                System.out.println("0) Sair");
                System.out.print("> ");

                int escolha = Integer.parseInt(sc.nextLine().trim());

                if (escolha == 0) {
                    System.out.println("Até mais!");
                    break;
                }

                String from, to;
                if (escolha == 7) {
                    // Mostrar algumas moedas suportadas
                    Map<String, String> supported = service.getSupportedCurrencies();
                    System.out.println("\nAlgumas moedas suportadas (código -> nome):");
                    supported.entrySet().stream().limit(20).forEach(e ->
                            System.out.printf("%s -> %s%n", e.getKey(), e.getValue()));
                    System.out.println("(Dica: códigos comuns: BRL, USD, EUR, GBP, JPY, ARS, CAD, AUD...)");

                    System.out.print("\nDigite a moeda de origem (ex.: BRL): ");
                    from = sc.nextLine().trim().toUpperCase();
                    System.out.print("Digite a moeda de destino (ex.: USD): ");
                    to = sc.nextLine().trim().toUpperCase();
                } else if (opcoes.containsKey(escolha)) {
                    from = opcoes.get(escolha)[0];
                    to = opcoes.get(escolha)[1];
                } else {
                    System.out.println("Opção inválida.\n");
                    continue;
                }

                double amount = lerValor(sc, "Valor a converter (use . ou ,): ");

                // Conversão
                ConversionResult res = service.convert(from, to, amount);
                System.out.println("\n" + res + "\n");
            } catch (NumberFormatException nfe) {
                System.out.println("Entrada inválida. Tente novamente.\n");
            } catch (IOException ioe) {
                System.out.println("Erro de rede/API: " + ioe.getMessage() + "\n");
            } catch (InterruptedException ie) {
                System.out.println("Operação cancelada.\n");
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                System.out.println("Erro inesperado: " + e.getMessage() + "\n");
            }
        }
    }

    private static double lerValor(Scanner sc, String prompt) {
        while (true) {
            System.out.print(prompt);
            String s = sc.nextLine().trim().replace(",", ".");
            try {
                double v = Double.parseDouble(s);
                if (v < 0) {
                    System.out.println("O valor precisa ser positivo.");
                    continue;
                }
                return v;
            } catch (NumberFormatException e) {
                System.out.println("Número inválido, tente de novo.");
            }
        }
    }
}

