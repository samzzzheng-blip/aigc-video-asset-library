package cn.frame;

import java.util.*;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Component;

@Component
class Database {
    private final SqlSessionTemplate sql;
    Database(SqlSessionTemplate sql) { this.sql = sql; }

    static Map<String,Object> args(Object... pairs) {
        var result = new HashMap<String,Object>();
        for (int i=0; i<pairs.length; i+=2) result.put((String)pairs[i],pairs[i+1]);
        return result;
    }
    <T> T one(String name, Map<String,Object> p) { return sql.selectOne("frame."+name,p); }
    List<Map<String,Object>> rows(String name, Map<String,Object> p) { return sql.selectList("frame."+name,p); }
    void write(String name, Map<String,Object> p) { sql.update("frame."+name,p); }
    void lock(long owner) { one("lockOwner",args("owner",owner)); }
}
