-- Supabase는 Data API(자동 REST API)용 역할 anon·authenticated에 public 스키마 권한을 기본으로 준다.
-- 이 앱은 Data API를 쓰지 않고 서버만 DB에 접속하므로, 혹시 Data API가 켜져 있어도 테이블이 노출되지 않게 권한을 뺀다.
-- 로컬·테스트 DB에는 이 역할이 없으므로 있을 때만 실행한다.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon')
       AND EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon, authenticated;
        REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM anon, authenticated;
        REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM anon, authenticated;
        -- 앞으로 만들 테이블에도 자동으로 권한이 붙지 않게
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM anon, authenticated;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM anon, authenticated;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON FUNCTIONS FROM anon, authenticated;
        REVOKE USAGE ON SCHEMA public FROM anon, authenticated;
    END IF;
END
$$;
