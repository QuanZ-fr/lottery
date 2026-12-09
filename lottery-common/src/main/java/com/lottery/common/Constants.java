package com.lottery.common;

public class Constants {

    public enum ResponseCode {
        SUCCESS("0000", "Success"),
        UN_ERROR("0001", "Request rejected"),
        ILLEGAL_PARAMETER("0002", "Invalid parameter"),
        INDEX_DUP("0003", "Duplicate request"),
        NO_UPDATE("0004", "Concurrent update, please retry"),
        LOSING_DRAW("D001", "No prize this time"),
        RULE_ERR("D002", "No activity matches this user profile"),
        NOT_CONSUMED_TAKE("D003", "Resuming an unfinished participation"),
        OUT_OF_STOCK("D004", "Activity is out of stock"),
        ERR_TOKEN("D005", "Stock unit already taken, please retry");

        private String code;
        private String info;

        ResponseCode(String code, String info) {
            this.code = code;
            this.info = info;
        }

        public String getCode() {
            return code;
        }

        public String getInfo() {
            return info;
        }

    }

    public static final class Global {
        public static final Long TREE_NULL_NODE = 0L;
    }

    public static final class RedisKey {

        // Stock counter of an activity
        private static final String LOTTERY_ACTIVITY_STOCK_COUNT = "lottery_activity_stock_count_";

        public static String KEY_LOTTERY_ACTIVITY_STOCK_COUNT(Long activityId) {
            return LOTTERY_ACTIVITY_STOCK_COUNT + activityId;
        }

        // Lock of one stock unit of an activity
        private static final String LOTTERY_ACTIVITY_STOCK_COUNT_TOKEN = "lottery_activity_stock_count_token_";

        public static String KEY_LOTTERY_ACTIVITY_STOCK_COUNT_TOKEN(Long activityId, Integer stockUsedCount) {
            return LOTTERY_ACTIVITY_STOCK_COUNT_TOKEN + activityId + "_" + stockUsedCount;
        }

    }

    public static final class NodeType {
        public static final Integer STEM = 1;
        public static final Integer FRUIT = 2;
    }

    public static final class RuleLimitType {
        public static final int EQUAL = 1;
        public static final int GT = 2;
        public static final int LT = 3;
        public static final int GE = 4;
        public static final int LE = 5;
        public static final int ENUM = 6;
    }

    public enum ActivityState {

        EDIT(1, "Editing"),
        ARRAIGNMENT(2, "Submitted for review"),
        REVOKE(3, "Review withdrawn"),
        PASS(4, "Approved"),
        DOING(5, "Running"),
        REFUSE(6, "Rejected"),
        CLOSE(7, "Closed"),
        OPEN(8, "Opened");

        private Integer code;
        private String info;

        ActivityState(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum StrategyMode {

        SINGLE(1, "Single probability"),

        ENTIRETY(2, "Overall probability");

        private Integer code;
        private String info;

        StrategyMode(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum DrawState {
        FAIL(0, "No prize this time"),

        SUCCESS(1, "Won"),

        Cover(2, "Fallback prize");

        private Integer code;
        private String info;

        DrawState(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum AwardState {

        WAIT(0, "Waiting for delivery"),

        SUCCESS(1, "Delivered"),

        FAILURE(2, "Delivery failed");

        private Integer code;
        private String info;

        AwardState(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum AwardType {
        DESC(1, "Text description"),
        RedeemCodeGoods(2, "Redeem code"),
        CouponGoods(3, "Coupon"),
        PhysicalGoods(4, "Physical prize");

        private Integer code;
        private String info;

        AwardType(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum Ids {
        SnowFlake,
        ShortCode,
        RandomNumeric;
    }

    public enum TaskState {

        NO_USED(0, "Unused"),
        USED(1, "Used");

        private Integer code;
        private String info;

        TaskState(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum GrantState {

        INIT(0, "Initial"),
        COMPLETE(1, "Complete"),
        FAIL(2, "Failed");

        private Integer code;
        private String info;

        GrantState(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }

    public enum MQState {
        INIT(0, "Initial"),
        COMPLETE(1, "Complete"),
        FAIL(2, "Failed");

        private Integer code;
        private String info;

        MQState(Integer code, String info) {
            this.code = code;
            this.info = info;
        }

        public Integer getCode() {
            return code;
        }

        public void setCode(Integer code) {
            this.code = code;
        }

        public String getInfo() {
            return info;
        }

        public void setInfo(String info) {
            this.info = info;
        }
    }


}
