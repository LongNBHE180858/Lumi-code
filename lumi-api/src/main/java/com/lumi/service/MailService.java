package com.lumi.service;

import com.lumi.config.Constants;
import com.lumi.domain.User;
import com.lumi.service.dto.PaymentReceiptDTO;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import tech.jhipster.config.JHipsterProperties;

/**
 * Service for sending emails asynchronously.
 * <p>
 * We use the {@link Async} annotation to send emails asynchronously.
 */
@Service
public class MailService {

    private static final Logger LOG = LoggerFactory.getLogger(MailService.class);

    private static final String USER = "user";

    private static final String BASE_URL = "baseUrl";

    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi");

    private static final Locale VIETNAMESE_VN = Locale.forLanguageTag("vi-VN");

    private static final DateTimeFormatter RECEIPT_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(
        ZoneId.of("Asia/Ho_Chi_Minh")
    );

    private static final DateTimeFormatter RECEIPT_TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(
        ZoneId.of("Asia/Ho_Chi_Minh")
    );

    private final JHipsterProperties jHipsterProperties;

    private final JavaMailSender javaMailSender;

    private final MessageSource messageSource;

    private final SpringTemplateEngine templateEngine;

    public MailService(
        JHipsterProperties jHipsterProperties,
        JavaMailSender javaMailSender,
        MessageSource messageSource,
        SpringTemplateEngine templateEngine
    ) {
        this.jHipsterProperties = jHipsterProperties;
        this.javaMailSender = javaMailSender;
        this.messageSource = messageSource;
        this.templateEngine = templateEngine;
    }

    @Async
    public void sendEmail(String to, String subject, String content, boolean isMultipart, boolean isHtml) {
        sendEmailSync(to, subject, content, isMultipart, isHtml);
    }

    private void sendEmailSync(String to, String subject, String content, boolean isMultipart, boolean isHtml) {
        LOG.debug("Send email[multipart '{}' and html '{}'] to '{}' with subject '{}'", isMultipart, isHtml, to, subject);

        // Prepare message using a Spring helper
        MimeMessage mimeMessage = javaMailSender.createMimeMessage();
        try {
            MimeMessageHelper message = new MimeMessageHelper(mimeMessage, isMultipart, StandardCharsets.UTF_8.name());
            message.setTo(to);
            message.setFrom(jHipsterProperties.getMail().getFrom());
            message.setSubject(subject);
            message.setText(content, isHtml);
            javaMailSender.send(mimeMessage);
            LOG.debug("Sent email to User '{}'", to);
        } catch (MailException | MessagingException e) {
            LOG.warn("Email could not be sent to user '{}'", to, e);
        }
    }

    @Async
    public void sendEmailFromTemplate(User user, String templateName, String titleKey) {
        sendEmailFromTemplateSync(user, templateName, titleKey);
    }

    private void sendEmailFromTemplateSync(User user, String templateName, String titleKey) {
        if (user.getEmail() == null) {
            LOG.debug("Email doesn't exist for user '{}'", user.getLogin());
            return;
        }
        Locale locale = Locale.forLanguageTag(user.getLangKey());
        Context context = new Context(locale);
        context.setVariable(USER, user);
        context.setVariable(BASE_URL, jHipsterProperties.getMail().getBaseUrl());
        if ("mail/creationEmail".equals(templateName)) {
            context.setVariable("initialPassword", Constants.ADMIN_CREATED_USER_PASSWORD);
        }
        String content = templateEngine.process(templateName, context);
        String subject = messageSource.getMessage(titleKey, null, locale);
        sendEmailSync(user.getEmail(), subject, content, false, true);
    }

    @Async
    public void sendActivationEmail(User user) {
        LOG.debug("Sending activation email to '{}'", user.getEmail());
        sendEmailFromTemplateSync(user, "mail/activationEmail", "email.activation.title");
    }

    @Async
    public void sendCreationEmail(User user) {
        LOG.debug("Sending creation email to '{}'", user.getEmail());
        sendEmailFromTemplateSync(user, "mail/creationEmail", "email.creation.title");
    }

    @Async
    public void sendPasswordResetMail(User user) {
        LOG.debug("Sending password reset email to '{}'", user.getEmail());
        sendEmailFromTemplateSync(user, "mail/passwordResetEmail", "email.reset.title");
    }

    /**
     * Gửi đồng bộ email biên nhận thanh toán. Trả về {@code true} nếu SMTP nhận thư, để bên gọi chỉ ghi nhận "đã gửi" khi thành công.
     */
    public boolean sendPaymentReceiptMail(String toEmail, PaymentReceiptDTO receipt) {
        Context context = new Context(VIETNAMESE);
        context.setVariable("parentName", receipt.getParentName());
        context.setVariable("orderCode", receipt.getOrderCode());
        context.setVariable("courseTitle", receipt.getCourseTitle());
        context.setVariable("studentName", receipt.getStudentName());
        context.setVariable("receiptDate", formatDate(receipt.getPaidAt()));
        context.setVariable("paidAt", formatTime(receipt.getPaidAt()));
        context.setVariable("paymentReference", receipt.getPaymentReference());
        context.setVariable("accessStartsAt", formatDate(receipt.getAccessStartsAt()));
        context.setVariable("accessExpiresAt", formatDate(receipt.getAccessExpiresAt()));
        context.setVariable("finalPriceInWords", receipt.getFinalPriceInWords());
        context.setVariable("originalPrice", formatMoney(receipt.getOriginalPrice()));
        context.setVariable("taxAmount", formatMoney(receipt.getTaxAmount()));
        context.setVariable("finalPrice", formatMoney(receipt.getFinalPrice()));
        context.setVariable(
            "receiptUrl",
            jHipsterProperties.getMail().getBaseUrl() + "/course-orders/" + receipt.getOrderId() + "/receipt"
        );
        try {
            String content = templateEngine.process("mail/paymentReceiptEmail", context);
            MimeMessage mimeMessage = javaMailSender.createMimeMessage();
            MimeMessageHelper message = new MimeMessageHelper(mimeMessage, false, StandardCharsets.UTF_8.name());
            message.setTo(toEmail);
            message.setFrom(jHipsterProperties.getMail().getFrom());
            message.setSubject("Biên nhận thanh toán đơn " + receipt.getOrderCode() + " - Lumi Education");
            message.setText(content, true);
            javaMailSender.send(mimeMessage);
            return true;
        } catch (MessagingException | RuntimeException e) {
            // RuntimeException gồm MailException và lỗi render template.
            LOG.warn("Payment receipt email could not be sent for order {}", receipt.getOrderId(), e);
            return false;
        }
    }

    private static String formatTime(Instant value) {
        return value == null ? null : RECEIPT_TIME_FORMAT.format(value);
    }

    private static String formatDate(Instant value) {
        return value == null ? null : RECEIPT_DATE_FORMAT.format(value);
    }

    private static String formatMoney(BigDecimal value) {
        return value == null ? null : NumberFormat.getCurrencyInstance(VIETNAMESE_VN).format(value);
    }

    public void sendOtpMail(String toEmail, String otpCode, String purposeDescription) {
        LOG.debug("Sending OTP email to '{}' with purpose '{}'", toEmail, purposeDescription);
        Context context = new Context(Locale.forLanguageTag("vi"));
        context.setVariable("otpCode", otpCode);
        context.setVariable("description", purposeDescription);
        context.setVariable(BASE_URL, jHipsterProperties.getMail().getBaseUrl());
        String content = templateEngine.process("mail/otpEmail", context);
        try {
            MimeMessage mimeMessage = javaMailSender.createMimeMessage();
            MimeMessageHelper message = new MimeMessageHelper(mimeMessage, false, StandardCharsets.UTF_8.name());
            message.setTo(toEmail);
            message.setFrom(jHipsterProperties.getMail().getFrom());
            message.setSubject("Mã xác thực OTP của bạn - Lumi Education");
            message.setText(content, true);
            javaMailSender.send(mimeMessage);
        } catch (MailException | MessagingException e) {
            LOG.warn("OTP email could not be sent to user '{}'", toEmail, e);
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Không thể gửi mã OTP. Vui lòng thử lại sau.",
                e
            );
        }
    }
}
