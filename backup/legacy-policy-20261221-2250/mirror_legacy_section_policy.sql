CREATE OR REPLACE FUNCTION public.mirror_legacy_section_policy()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
begin
    update public.base_setting set int_value=new.is_active::integer where name='IsActive_'||new.section_key;
    update public.base_setting set text_value=new.subscription where name='Subscription_'||new.section_key;
    update public.base_setting set text_value=new.account where name='Account_'||new.section_key;
    return new;
end $function$

