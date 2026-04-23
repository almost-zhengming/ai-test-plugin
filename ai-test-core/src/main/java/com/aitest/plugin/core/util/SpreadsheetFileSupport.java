package com.aitest.plugin.core.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class SpreadsheetFileSupport {

    private SpreadsheetFileSupport() {
    }

    public static Path write(Path path,
                             String format,
                             List<String> columns,
                             List<List<Object>> rows) throws Exception {
        String normalized = normalizeFormat(format);
        if ("xlsx".equals(normalized)) {
            writeXlsx(path, safeColumns(columns), safeRows(rows));
        } else {
            writeCsv(path, safeColumns(columns), safeRows(rows));
        }
        return path;
    }

    public static SpreadsheetData read(Path path, int maxRows) throws Exception {
        if (path == null || !Files.exists(path)) {
            throw new IOException("文件不存在: " + String.valueOf(path));
        }
        String format = detectFormat(path);
        if ("xlsx".equals(format)) {
            return readXlsx(path, maxRows);
        }
        return readCsv(path, maxRows);
    }

    public static String detectFormat(Path path) throws Exception {
        String fileName = path == null || path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".xlsx")) {
            return "xlsx";
        }
        if (fileName.endsWith(".csv")) {
            return "csv";
        }
        byte[] bytes = Files.readAllBytes(path);
        if (looksLikeZip(bytes)) {
            return "xlsx";
        }
        return "csv";
    }

    private static List<String> safeColumns(List<String> columns) {
        return columns == null ? Collections.<String>emptyList() : columns;
    }

    private static List<List<Object>> safeRows(List<List<Object>> rows) {
        return rows == null ? Collections.<List<Object>>emptyList() : rows;
    }

    private static String normalizeFormat(String format) {
        String normalized = format == null ? "" : format.trim().toLowerCase(Locale.ROOT);
        return "xlsx".equals(normalized) ? "xlsx" : "csv";
    }

    private static void writeCsv(Path path,
                                 List<String> columns,
                                 List<List<Object>> rows) throws Exception {
        OutputStreamWriter writer = new OutputStreamWriter(Files.newOutputStream(path), StandardCharsets.UTF_8);
        try {
            writeCsvRow(writer, stringifyRow(columns));
            for (List<Object> row : rows) {
                writeCsvRow(writer, stringifyObjects(row));
            }
        } finally {
            writer.close();
        }
    }

    private static void writeCsvRow(OutputStreamWriter writer, List<String> values) throws Exception {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(escapeCsv(values.get(i)));
        }
        writer.write("\r\n");
    }

    private static SpreadsheetData readCsv(Path path, int maxRows) throws Exception {
        String text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        List<List<String>> parsed = parseCsv(text);
        List<String> columns = parsed.isEmpty() ? Collections.<String>emptyList() : parsed.get(0);
        List<List<String>> rows = new ArrayList<List<String>>();
        boolean truncated = false;
        for (int i = 1; i < parsed.size(); i++) {
            if (maxRows > 0 && rows.size() >= maxRows) {
                truncated = true;
                break;
            }
            rows.add(parsed.get(i));
        }
        return new SpreadsheetData("csv", columns, rows, truncated);
    }

    private static void writeXlsx(Path path,
                                  List<String> columns,
                                  List<List<Object>> rows) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(output);
        try {
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml());
            writeZipEntry(zip, "_rels/.rels", buildRootRelsXml());
            writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml());
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml());
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildSheetXml(columns, rows));
        } finally {
            zip.close();
        }
        Files.write(path, output.toByteArray());
    }

    private static SpreadsheetData readXlsx(Path path, int maxRows) throws Exception {
        Map<String, byte[]> entries = readZipEntries(Files.readAllBytes(path));
        byte[] sheetBytes = entries.get("xl/worksheets/sheet1.xml");
        if (sheetBytes == null) {
            throw new IOException("缺少 xl/worksheets/sheet1.xml");
        }
        javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        org.w3c.dom.Document document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(sheetBytes));
        org.w3c.dom.NodeList rowNodes = document.getElementsByTagName("row");
        List<List<String>> parsedRows = new ArrayList<List<String>>();
        for (int i = 0; i < rowNodes.getLength(); i++) {
            org.w3c.dom.Element rowElement = (org.w3c.dom.Element) rowNodes.item(i);
            org.w3c.dom.NodeList cellNodes = rowElement.getElementsByTagName("c");
            List<String> row = new ArrayList<String>();
            for (int j = 0; j < cellNodes.getLength(); j++) {
                org.w3c.dom.Element cell = (org.w3c.dom.Element) cellNodes.item(j);
                row.add(readCellValue(cell));
            }
            parsedRows.add(row);
        }
        List<String> columns = parsedRows.isEmpty() ? Collections.<String>emptyList() : parsedRows.get(0);
        List<List<String>> rows = new ArrayList<List<String>>();
        boolean truncated = false;
        for (int i = 1; i < parsedRows.size(); i++) {
            if (maxRows > 0 && rows.size() >= maxRows) {
                truncated = true;
                break;
            }
            rows.add(parsedRows.get(i));
        }
        return new SpreadsheetData("xlsx", columns, rows, truncated);
    }

    private static String readCellValue(org.w3c.dom.Element cell) {
        if (cell == null) {
            return "";
        }
        String type = cell.getAttribute("t");
        if ("inlineStr".equals(type)) {
            org.w3c.dom.NodeList isNodes = cell.getElementsByTagName("is");
            if (isNodes.getLength() == 0) {
                return "";
            }
            org.w3c.dom.Element is = (org.w3c.dom.Element) isNodes.item(0);
            return collectText(is).trim();
        }
        org.w3c.dom.NodeList vNodes = cell.getElementsByTagName("v");
        if (vNodes.getLength() == 0) {
            return "";
        }
        String value = vNodes.item(0).getTextContent();
        if ("b".equals(type)) {
            return "1".equals(value) ? "true" : "false";
        }
        return value == null ? "" : value.trim();
    }

    private static String collectText(org.w3c.dom.Node node) {
        if (node == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        org.w3c.dom.NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            org.w3c.dom.Node child = children.item(i);
            short type = child.getNodeType();
            if (type == org.w3c.dom.Node.TEXT_NODE || type == org.w3c.dom.Node.CDATA_SECTION_NODE) {
                builder.append(child.getTextContent());
            } else {
                builder.append(collectText(child));
            }
        }
        return builder.toString();
    }

    private static Map<String, byte[]> readZipEntries(byte[] bytes) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<String, byte[]>();
        ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes));
        try {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = zip.read(buffer)) >= 0) {
                    output.write(buffer, 0, read);
                }
                entries.put(entry.getName(), output.toByteArray());
                zip.closeEntry();
            }
        } finally {
            zip.close();
        }
        return entries;
    }

    private static void writeZipEntry(ZipOutputStream zip, String name, String text) throws Exception {
        ZipEntry entry = new ZipEntry(name);
        zip.putNextEntry(entry);
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String buildContentTypesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/xl/workbook.xml\" "
            + "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" "
            + "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            + "</Types>";
    }

    private static String buildRootRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" "
            + "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" "
            + "Target=\"xl/workbook.xml\"/>"
            + "</Relationships>";
    }

    private static String buildWorkbookXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
            + "<sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
            + "</workbook>";
    }

    private static String buildWorkbookRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" "
            + "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" "
            + "Target=\"worksheets/sheet1.xml\"/>"
            + "</Relationships>";
    }

    private static String buildSheetXml(List<String> columns, List<List<Object>> rows) {
        StringBuilder builder = new StringBuilder();
        builder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
            .append("<sheetData>");
        int rowIndex = 1;
        builder.append(buildSheetRow(rowIndex++, stringifyRow(columns)));
        for (List<Object> row : rows) {
            builder.append(buildSheetRow(rowIndex++, stringifyObjects(row)));
        }
        builder.append("</sheetData></worksheet>");
        return builder.toString();
    }

    private static String buildSheetRow(int rowIndex, List<String> values) {
        StringBuilder builder = new StringBuilder();
        builder.append("<row r=\"").append(rowIndex).append("\">");
        for (int i = 0; i < values.size(); i++) {
            String cellRef = columnName(i) + rowIndex;
            String value = values.get(i);
            if (looksNumeric(value)) {
                builder.append("<c r=\"").append(cellRef).append("\"><v>")
                    .append(escapeXml(value))
                    .append("</v></c>");
            } else if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
                builder.append("<c r=\"").append(cellRef).append("\" t=\"b\"><v>")
                    .append(Boolean.parseBoolean(value) ? "1" : "0")
                    .append("</v></c>");
            } else {
                builder.append("<c r=\"").append(cellRef).append("\" t=\"inlineStr\"><is><t>")
                    .append(escapeXml(value))
                    .append("</t></is></c>");
            }
        }
        builder.append("</row>");
        return builder.toString();
    }

    private static List<String> stringifyRow(List<String> values) {
        List<String> result = new ArrayList<String>();
        if (values == null) {
            return result;
        }
        for (String value : values) {
            result.add(value == null ? "" : value);
        }
        return result;
    }

    private static List<String> stringifyObjects(List<Object> values) {
        List<String> result = new ArrayList<String>();
        if (values == null) {
            return result;
        }
        for (Object value : values) {
            result.add(value == null ? "" : String.valueOf(value));
        }
        return result;
    }

    private static String escapeCsv(String value) {
        String normalized = value == null ? "" : value;
        boolean needQuotes = normalized.contains(",") || normalized.contains("\"") || normalized.contains("\n") || normalized.contains("\r");
        if (!needQuotes) {
            return normalized;
        }
        return "\"" + normalized.replace("\"", "\"\"") + "\"";
    }

    private static List<List<String>> parseCsv(String text) throws Exception {
        List<List<String>> rows = new ArrayList<List<String>>();
        java.io.BufferedReader reader = new java.io.BufferedReader(new StringReader(text == null ? "" : text));
        StringBuilder currentField = new StringBuilder();
        List<String> currentRow = new ArrayList<String>();
        boolean inQuotes = false;
        int ch;
        while ((ch = reader.read()) >= 0) {
            char c = (char) ch;
            if (inQuotes) {
                if (c == '"') {
                    reader.mark(1);
                    int next = reader.read();
                    if (next == '"') {
                        currentField.append('"');
                    } else {
                        inQuotes = false;
                        if (next >= 0) {
                            reader.reset();
                        }
                    }
                } else {
                    currentField.append(c);
                }
                continue;
            }
            if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                currentRow.add(currentField.toString());
                currentField.setLength(0);
            } else if (c == '\n') {
                currentRow.add(currentField.toString());
                currentField.setLength(0);
                rows.add(currentRow);
                currentRow = new ArrayList<String>();
            } else if (c != '\r') {
                currentField.append(c);
            }
        }
        if (currentField.length() > 0 || !currentRow.isEmpty()) {
            currentRow.add(currentField.toString());
            rows.add(currentRow);
        }
        return rows;
    }

    private static boolean looksLikeZip(byte[] bytes) {
        return bytes != null
            && bytes.length >= 4
            && bytes[0] == 0x50
            && bytes[1] == 0x4B
            && bytes[2] == 0x03
            && bytes[3] == 0x04;
    }

    private static boolean looksNumeric(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        try {
            Double.parseDouble(trimmed);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String columnName(int index) {
        StringBuilder builder = new StringBuilder();
        int current = index;
        while (current >= 0) {
            builder.insert(0, (char) ('A' + (current % 26)));
            current = (current / 26) - 1;
        }
        return builder.toString();
    }

    private static String escapeXml(String value) {
        String normalized = value == null ? "" : value;
        return normalized
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;");
    }

    public static final class SpreadsheetData {
        private final String format;
        private final List<String> columns;
        private final List<List<String>> rows;
        private final boolean truncated;

        public SpreadsheetData(String format,
                               List<String> columns,
                               List<List<String>> rows,
                               boolean truncated) {
            this.format = format == null ? "csv" : format;
            this.columns = columns == null ? Collections.<String>emptyList() : Collections.unmodifiableList(new ArrayList<String>(columns));
            List<List<String>> rowCopies = new ArrayList<List<String>>();
            if (rows != null) {
                for (List<String> row : rows) {
                    rowCopies.add(row == null ? Collections.<String>emptyList() : Collections.unmodifiableList(new ArrayList<String>(row)));
                }
            }
            this.rows = Collections.unmodifiableList(rowCopies);
            this.truncated = truncated;
        }

        public String getFormat() {
            return format;
        }

        public List<String> getColumns() {
            return columns;
        }

        public List<List<String>> getRows() {
            return rows;
        }

        public boolean isTruncated() {
            return truncated;
        }
    }
}
