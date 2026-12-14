package com.lumi.service.storage;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Locale;
import java.util.zip.*;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CourseFileValidator {

    public enum Kind {
        DOCUMENT,
        VIDEO,
        THUMBNAIL,
    }

    public record ValidatedFile(Path path, String name, String mimeType) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            Files.deleteIfExists(path);
        }
    }

    public ValidatedFile validate(MultipartFile upload, Kind kind) {
        return validate(upload, kind, false);
    }

    public ValidatedFile validateAvatar(MultipartFile upload) {
        if (upload != null && upload.getSize() > 5 * 1024 * 1024L) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Ảnh đại diện không được vượt quá 5 MB.");
        }
        return validate(upload, Kind.THUMBNAIL, true);
    }

    private ValidatedFile validate(MultipartFile upload, Kind kind, boolean avatar) {
        if (upload == null || upload.isEmpty()) throw invalid("File is empty");
        String original = upload.getOriginalFilename();
        if (original == null) throw invalid("File name is required");
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.isBlank() || name.length() > 255 || name.chars().anyMatch(c -> Character.isISOControl(c))) throw invalid(
            "Invalid file name"
        );
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        Path temp = null;
        try {
            temp = Files.createTempFile("lumi-course-", ".upload");
            upload.transferTo(temp);
            String mime = switch (kind) {
                case DOCUMENT -> document(temp, extension);
                case VIDEO -> video(temp, extension);
                case THUMBNAIL -> image(temp, extension, avatar);
            };
            return new ValidatedFile(temp, avatar ? "avatar.png" : name, mime);
        } catch (Exception failure) {
            if (temp != null) try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {}
            if (failure instanceof ResponseStatusException response) throw response;
            throw invalid("File content is invalid or cannot be read");
        }
    }

    private String document(Path file, String extension) throws Exception {
        if (extension.equals("pdf")) {
            try (var input = Files.newInputStream(file)) {
                if (!new String(input.readNBytes(5), StandardCharsets.US_ASCII).equals("%PDF-")) throw invalid("Invalid PDF");
            }
            try (var input = new RandomAccessFile(file.toFile(), "r")) {
                input.seek(Math.max(0, input.length() - 1024));
                byte[] tail = new byte[(int) Math.min(1024, input.length())];
                input.readFully(tail);
                if (!new String(tail, StandardCharsets.US_ASCII).contains("%%EOF")) throw invalid("Incomplete PDF");
            }
            return "application/pdf";
        }
        if (!extension.equals("docx") && !extension.equals("pptx")) throw invalid("Lesson documents must be PDF, DOCX or PPTX");
        boolean isPptx = extension.equals("pptx");
        String mainPart = isPptx ? "ppt/presentation.xml" : "word/document.xml";
        String mainContentType = isPptx
            ? "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"
            : "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml";
        String mimeType = isPptx
            ? "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        String vbaPart = isPptx ? "ppt/vbaProject.bin" : "word/vbaProject.bin";
        String docLabel = isPptx ? "PPTX" : "DOCX";

        try (ZipFile zip = new ZipFile(file.toFile())) {
            if (
                zip.getEntry("[Content_Types].xml") == null || zip.getEntry(mainPart) == null || zip.getEntry("_rels/.rels") == null
            ) throw invalid("Invalid " + docLabel + " package");
            if (zip.getEntry(vbaPart) != null) throw invalid("Macro-enabled documents are not supported");
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            byte[] content;
            try (var input = zip.getInputStream(zip.getEntry("[Content_Types].xml"))) {
                content = input.readNBytes(1024 * 1024 + 1);
            }
            if (content.length > 1024 * 1024) throw invalid(docLabel + " manifest is too large");
            var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(content));
            var entries = document.getElementsByTagNameNS("http://schemas.openxmlformats.org/package/2006/content-types", "Override");
            boolean validMain = false;
            for (int i = 0; i < entries.getLength(); i++) {
                var entry = (org.w3c.dom.Element) entries.item(i);
                if (
                    ("/" + mainPart).equals(entry.getAttribute("PartName")) && mainContentType.equals(entry.getAttribute("ContentType"))
                ) validMain = true;
            }
            if (!validMain) throw invalid("Invalid " + docLabel + " content type");
        }
        return mimeType;
    }

    private String video(Path file, String extension) throws IOException {
        try (var input = Files.newInputStream(file)) {
            byte[] header = input.readNBytes(32);
            if (
                !extension.equals("mp4") || header.length < 12 || !new String(header, 4, 4, StandardCharsets.US_ASCII).equals("ftyp")
            ) throw invalid("Video must be an MP4 file");
        }
        return "video/mp4";
    }

    private String image(Path file, String extension, boolean avatar) throws IOException {
        if (!java.util.Set.of("png", "jpg", "jpeg").contains(extension)) throw invalid("Thumbnail must be PNG or JPEG");
        BufferedImage source;
        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalid("Invalid thumbnail image");
            var reader = readers.next();
            try {
                reader.setInput(input);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                boolean jpeg = format.equals("jpeg") && (extension.equals("jpg") || extension.equals("jpeg"));
                if (!jpeg && !(format.equals("png") && extension.equals("png"))) throw invalid(
                    "Thumbnail must match PNG or JPEG extension"
                );
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels < 1 || pixels > (avatar ? 16_000_000L : 40_000_000L)) throw invalid("Image dimensions are too large");
                source = reader.read(0);
                if (source == null) throw invalid("Invalid thumbnail image");
                if (!avatar) return jpeg ? "image/jpeg" : "image/png";
            } finally {
                reader.dispose();
            }
        }
        int side = Math.min(source.getWidth(), source.getHeight());
        int left = (source.getWidth() - side) / 2;
        int top = (source.getHeight() - side) / 2;
        int size = Math.min(512, side);
        var cropped = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = cropped.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, size, size, left, top, left + side, top + side, null);
        } finally {
            graphics.dispose();
        }
        try (var output = Files.newOutputStream(file)) {
            if (!ImageIO.write(cropped, "png", output)) throw new IOException("Cannot encode avatar");
        }
        return "image/png";
    }

    private ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
