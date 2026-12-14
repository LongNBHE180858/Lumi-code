package com.lumi.web.rest.vm;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * View Model for 2FA Login verification.
 */
public class Login2faVM {

    @NotBlank
    private String challengeId;

    @NotBlank
    @Pattern(regexp = "\\d{6}")
    private String otpCode;

    @Size(max = 255)
    private String deviceInfo;

    @Pattern(regexp = "[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    private String browserId;

    private boolean terminateOtherSessions;

    private boolean switchBrowserAccount;

    public String getBrowserId() {
        return browserId;
    }

    public void setBrowserId(String browserId) {
        this.browserId = browserId;
    }

    public boolean isTerminateOtherSessions() {
        return terminateOtherSessions;
    }

    public void setTerminateOtherSessions(boolean terminateOtherSessions) {
        this.terminateOtherSessions = terminateOtherSessions;
    }

    public boolean isSwitchBrowserAccount() {
        return switchBrowserAccount;
    }

    public void setSwitchBrowserAccount(boolean switchBrowserAccount) {
        this.switchBrowserAccount = switchBrowserAccount;
    }

    public Login2faVM() {}

    public String getChallengeId() {
        return challengeId;
    }

    public void setChallengeId(String challengeId) {
        this.challengeId = challengeId;
    }

    public String getOtpCode() {
        return otpCode;
    }

    public void setOtpCode(String otpCode) {
        this.otpCode = otpCode;
    }

    public String getDeviceInfo() {
        return deviceInfo;
    }

    public void setDeviceInfo(String deviceInfo) {
        this.deviceInfo = deviceInfo;
    }

    @Override
    public String toString() {
        return "Login2faVM{challengeId='" + challengeId + "'}";
    }
}
