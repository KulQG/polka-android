package ru.polkann.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Catalog {
    static final String ORIGIN = "https://lk.lib-nn.ru";
    private static final Pattern WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern FUND_PATH = Pattern.compile("^/fund/1/(\\d+)(?:[?#].*)?$");
    private static final Pattern PAGE_COUNT = Pattern.compile("Страница\\s+\\d+\\s+из\\s+(\\d+)");
    private static final Pattern TOTAL = Pattern.compile("Показано\\s+[\\d\\s–-]+из\\s+([\\d\\s]+?)(?:\\s+Страница|$)");
    private Map<Integer, Library> directory;

    static final class Library {
        final int id;
        final String address, key, name, district;
        final double latitude, longitude;

        Library(int id, String address, String name, String district, double latitude, double longitude) {
            this.id = id;
            this.address = shortAddress(address);
            String addressKey = addressKey(this.address);
            this.key = addressKey.isEmpty() ? "branch-" + id : addressKey;
            this.name = name;
            this.district = district.replaceFirst("^[\"«]?Централизованная библиотечная система[\"»]?\\s*", "");
            this.latitude = latitude;
            this.longitude = longitude;
        }

        boolean onMap() {
            return Double.isFinite(latitude) && Double.isFinite(longitude) &&
                latitude >= -85 && latitude <= 85 && Math.abs(longitude) <= 180 &&
                (latitude != 0 || longitude != 0);
        }
    }

    static final class Author {
        final int id;
        final String name;

        Author(int id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override public String toString() { return name; }
    }

    static final class Edition {
        final int id;
        final String title, work, author, publisher, year;
        List<Holding> holdings;
        boolean failed;

        Edition(int id, String title, String author, String publisher, String year) {
            this.id = id;
            this.title = title;
            this.work = title.split("\\s+:\\s+|\\s+/\\s+", 2)[0].replaceAll("^[«»]+|[«»]+$", "").trim();
            this.author = author;
            this.publisher = publisher;
            this.year = year;
        }

        String group() { return normalize(work) + "|" + normalize(author); }
    }

    static final class Holding {
        final Library library;
        final Integer funded, available;
        final String timestamp;

        Holding(Library library, Integer funded, Integer available, String timestamp) {
            this.library = library;
            this.funded = funded;
            this.available = available;
            this.timestamp = timestamp;
        }
    }

    static final class Query {
        final String title, author;
        final Integer libraryId;

        Query(String title, String author, Integer libraryId) {
            this.title = title;
            this.author = author;
            this.libraryId = libraryId;
        }
    }

    static final class Page {
        final List<Edition> editions;
        final Map<Integer, Library> libraries;
        final Set<Integer> selectedLibraries;
        final int total, next;

        Page(List<Edition> editions, Map<Integer, Library> libraries, Set<Integer> selectedLibraries, int total, int next) {
            this.editions = editions;
            this.libraries = libraries;
            this.selectedLibraries = selectedLibraries;
            this.total = total;
            this.next = next;
        }
    }

    String request(String path, Map<String, String> parameters, boolean ajax) throws IOException {
        StringBuilder address = new StringBuilder(ORIGIN).append(path);
        String separator = "?";
        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            address.append(separator).append(parameter.getKey()).append('=')
                .append(URLEncoder.encode(parameter.getValue(), "UTF-8"));
            separator = "&";
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(address.toString()).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(12_000);
        connection.setRequestProperty("User-Agent", "PolkaAndroid/1.0");
        connection.setRequestProperty("Accept", ajax ? "application/json" : "text/html");
        if (ajax) connection.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("Catalogue HTTP " + status);
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream body = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = input.read(buffer)) != -1) {
                    if (body.size() + length > 4_000_000) throw new IOException("Catalogue response too large");
                    body.write(buffer, 0, length);
                }
                return new String(body.toByteArray(), StandardCharsets.UTF_8).replaceFirst("^\uFEFF", "");
            }
        } finally {
            connection.disconnect();
        }
    }

    synchronized Map<Integer, Library> libraries() throws IOException {
        if (directory != null) return directory;
        Map<Integer, Library> loaded = parseLibraries(Jsoup.parse(request("/", Collections.emptyMap(), false)));
        if (loaded.isEmpty()) throw new IOException("Catalogue did not return library addresses");
        directory = Collections.unmodifiableMap(loaded);
        return directory;
    }

    static Map<Integer, Library> parseLibraries(Document document) {
        Map<Integer, Library> found = new LinkedHashMap<>();
        for (Element row : document.select("#SetupQueryFundDialog-View .shui-row[data-shui-id]")) {
            Integer id = number(row.attr("data-shui-id"));
            String address = row.select(".shui-address").text();
            if (id != null && !address.isEmpty()) found.put(id, new Library(id, address,
                row.select(".shui-name").text(), row.select(".shui-cbs").text(),
                coordinate(row, "latitude"), coordinate(row, "longitude")));
        }
        return found;
    }

    List<Author> authors(String query) throws IOException, JSONException {
        JSONArray matches = new JSONObject(request("/suggest_plain.ajax", params(
            "queryCatalogue", "1", "queryField", "author", "queryFilter", query,
            "resultPageSize", "50", "resultPageNumber", "1"), true)).optJSONArray("suggestions");
        List<Author> result = new ArrayList<>();
        if (matches == null) return result;
        for (int i = 0; i < matches.length(); i++) {
            JSONObject match = matches.getJSONObject(i);
            result.add(new Author(match.getInt("id"), match.getString("alias")));
        }
        return result;
    }

    Page search(Query query, int page) throws IOException, JSONException {
        Author author = null;
        if (!query.author.isEmpty()) {
            String[] tokens = normalize(query.author).split(" ");
            String token = Arrays.stream(tokens).max(java.util.Comparator.comparingInt(String::length)).orElse("");
            if (token.length() >= 2) {
                try {
                    List<Author> matches = new ArrayList<>();
                    for (Author option : authors(token)) {
                        if (matchesAuthor(query.author, option.name)) matches.add(option);
                    }
                    if (matches.size() == 1) author = matches.get(0);
                } catch (IOException | JSONException ignored) {
                    // The catalogue can also search the author's text directly.
                }
            }
        }

        Map<Integer, Library> libraries;
        try {
            libraries = libraries();
        } catch (IOException error) {
            libraries = Collections.emptyMap();
        }

        Set<Integer> selection = query.libraryId == null ? Collections.emptySet() :
            Collections.singleton(query.libraryId);

        JSONArray conditions = new JSONArray();
        if (author != null) conditions.put(condition("author", "EQUALS",
            new JSONObject().put("id", String.valueOf(author.id)).put("alias", author.name), true));
        if (!query.title.isEmpty()) conditions.put(condition("title", "MORPHOLOGICALLY_EQUALS",
            new JSONObject().put("alias", query.title), conditions.length() == 0));
        String fund = selection.isEmpty() ? "" : new JSONObject().put("enabled", true)
            .put("libraries", new JSONArray(selection)).toString();
        Document document = Jsoup.parse(request("/search", params(
            "searchType", "COMBINED", "queryCatalogue", "1",
            "queryForm", conditions.length() == 0 ? "" : conditions.toString(),
            "queryFulltext", conditions.length() == 0 ? query.author : "",
            "queryFund", fund, "resultShowMode", "WEBFORM", "resultSortTag", "title",
            "resultSortDir", "ASCENDING", "resultPageNumber", String.valueOf(page), "resultPageSize", "25"), false));
        return parsePage(document, libraries, selection, page, author == null ? query.author : "");
    }

    private static JSONObject condition(String field, String operator, JSONObject value, boolean first) throws JSONException {
        JSONObject condition = new JSONObject().put("fieldTag", field).put("operator", operator).put("value", value);
        if (first) condition.put("logic", JSONObject.NULL);
        return condition;
    }

    static Page parsePage(Document document, Map<Integer, Library> libraries, Set<Integer> selection,
                          int page, String authorFilter) throws IOException {
        Element pane = document.getElementById("paneResult_COMBINED");
        if (pane == null) throw new IOException("Catalogue did not return a result pane");
        List<Edition> editions = new ArrayList<>();
        for (Element row : pane.select(".shui-search-result-row")) {
            Element link = row.selectFirst("a[href^=/fund/1/]");
            String title = row.select(".shui-record-title").text();
            if (link == null || title.isEmpty()) continue;
            Matcher match = FUND_PATH.matcher(link.attr("href"));
            if (!match.matches()) continue;
            Map<String, String> details = new LinkedHashMap<>();
            for (Element detail : row.select(".shui-record-value")) {
                String[] pair = detail.text().split(":", 2);
                if (pair.length == 2) details.put(pair[0].trim(), pair[1].trim());
            }
            String author = details.getOrDefault("Автор(ы)", "");
            if (!authorFilter.isEmpty() && !matchesAuthor(authorFilter, author)) continue;
            editions.add(new Edition(Integer.parseInt(match.group(1)), title, author,
                details.getOrDefault("Издательство", ""), details.getOrDefault("Год", "")));
        }
        Element summary = pane.selectFirst(".shui-fix-row");
        String status = summary == null ? "" : summary.text();
        Matcher pages = PAGE_COUNT.matcher(status);
        Matcher total = TOTAL.matcher(status);
        int next = pages.find() && page < Integer.parseInt(pages.group(1)) ? page + 1 : 0;
        return new Page(editions, libraries, selection,
            total.find() ? Integer.parseInt(total.group(1).replaceAll("\\s", "")) : editions.size(), next);
    }

    List<Holding> holdings(Edition edition, Page page) throws IOException {
        Document document = Jsoup.parse(request("/fund/1/" + edition.id, Collections.emptyMap(), false));
        List<Holding> found = parseFund(document, page.libraries, page.selectedLibraries);
        List<Holding> checked = new ArrayList<>();
        for (Holding item : found) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Interrupted");
            if (item.available != null) {
                checked.add(item);
                continue;
            }
            try {
                JSONObject status = new JSONObject(request("/library_fund_info.ajax", params(
                    "catalogue", "1", "record", String.valueOf(edition.id), "library",
                    String.valueOf(item.library.id)), true));
                Integer counted = number(status.optString("funded"));
                checked.add(new Holding(item.library, counted == null ? item.funded : counted,
                    number(status.optString("available")), status.optString("timestamp", "")));
            } catch (IOException | JSONException error) {
                checked.add(item);
            }
        }
        return checked;
    }

    static List<Holding> parseFund(Document document, Map<Integer, Library> libraries, Set<Integer> selection) throws IOException {
        Element fund = document.selectFirst(".shui-library-list");
        if (fund == null) throw new IOException("Catalogue did not return library holdings");
        List<Holding> found = new ArrayList<>();
        for (Element row : fund.select(".shui-library-instance-info[data-shui-id]")) {
            Integer id = number(row.attr("data-shui-id"));
            if (id == null || (!selection.isEmpty() && !selection.contains(id))) continue;
            Library library = libraries.get(id);
            if (library == null) library = new Library(id, row.select(".shui-library-address").text(),
                row.select(".shui-library-name").text(), row.select(".shui-library-cbs").text(),
                coordinate(row, "latitude"), coordinate(row, "longitude"));
            found.add(new Holding(library, number(row.attr("data-shui-funded")),
                number(row.attr("data-shui-available")), ""));
        }
        return found;
    }

    static String normalize(String value) {
        return WORDS.matcher(value.toLowerCase(Locale.ROOT).replace('ё', 'е')).replaceAll(" ").trim();
    }

    static String shortAddress(String value) {
        return value.replaceFirst("(?iu)^г\\.?\\s*Нижний Новгород,\\s*", "");
    }

    static String addressKey(String value) {
        return normalize(value).replaceFirst("^(?:г )?нижний новгород ", "").replaceAll(
            "(^| )(?:ул(?:ица)?|пр(?:оспект)?|пер(?:еулок)?|д(?:ом)?(?= \\d))(?= )", "").replace(" ", "");
    }

    static boolean matchesAuthor(String query, String value) {
        String[] parts = normalize(value).split(" ");
        List<String> wanted = Arrays.asList(normalize(query).split(" "));
        if (parts[0].isEmpty() || !wanted.contains(parts[0])) return false;
        for (String token : wanted) {
            boolean matches = Arrays.asList(parts).contains(token);
            for (int i = 1; i < parts.length && !matches && token.length() == 1; i++) {
                matches = parts[i].startsWith(token);
            }
            if (!matches) return false;
        }
        return true;
    }

    private static Integer number(String text) {
        try {
            int value = Integer.parseInt(text.trim());
            return value >= 0 ? value : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static double coordinate(Element row, String axis) {
        try {
            return Double.parseDouble(row.attr("data-shui-" + axis));
        } catch (NumberFormatException invalid) {
            return Double.NaN;
        }
    }

    private static Map<String, String> params(String... pairs) {
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) params.put(pairs[i], pairs[i + 1]);
        return params;
    }
}
