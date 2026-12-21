package com.dong.util;

import org.apache.commons.dbutils.BeanProcessor;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Date;

/**
 * 兼容 MySQL Connector/J 8.x 的 BeanProcessor。
 * 背景：新版驱动的 ResultSet.getObject() 对 DATETIME 列返回 java.time.LocalDateTime，
 * 而 DBUtils 自带的 BeanProcessor 只按 setter 参数类型硬塞，遇到
 * LocalDateTime -> java.util.Date 就抛 "incompatible types"。
 * 这里重写 processColumn，把 java.time 类型统一转成 java.util.Date 再装配。
 */
public class CompatBeanProcessor extends BeanProcessor {

    @Override
    protected Object processColumn(java.sql.ResultSet rs, int index, Class<?> propType) throws SQLException {
        Object value = rs.getObject(index);
        if (value == null) {
            // 基本类型字段给默认值，避免 NPE（父类行为保持一致）
            if (!propType.isPrimitive()) {
                return null;
            }
            if (propType == boolean.class) return Boolean.FALSE;
            if (propType == byte.class) return (byte) 0;
            if (propType == short.class) return (short) 0;
            if (propType == int.class) return 0;
            if (propType == long.class) return 0L;
            if (propType == float.class) return 0F;
            if (propType == double.class) return 0D;
            return null;
        }

        // 目标字段是 Date（或其子类），把驱动给的 java.time / Timestamp 统一转换
        if (Date.class.isAssignableFrom(propType)) {
            Date date = toDate(value);
            if (date != null) {
                if (propType == java.sql.Date.class) return new java.sql.Date(date.getTime());
                if (propType == java.sql.Time.class) return new java.sql.Time(date.getTime());
                if (propType == Timestamp.class) return new Timestamp(date.getTime());
                return date;
            }
        }
        return super.processColumn(rs, index, propType);
    }

    /** java.time.* / java.sql.Timestamp -> java.util.Date */
    private Date toDate(Object value) {
        if (value instanceof Date d) {
            return d;
        }
        if (value instanceof LocalDateTime ldt) {
            return Date.from(ldt.atZone(ZoneId.systemDefault()).toInstant());
        }
        if (value instanceof LocalDate ld) {
            return Date.from(ld.atStartOfDay(ZoneId.systemDefault()).toInstant());
        }
        if (value instanceof LocalTime lt) {
            return Date.from(lt.atDate(LocalDate.now()).atZone(ZoneId.systemDefault()).toInstant());
        }
        return null;
    }
}
