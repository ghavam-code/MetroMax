CREATE OR REPLACE FUNCTION public.feature_allowed(p_user bigint, p_feature text)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
    select coalesce(bool_and(coalesce(active.int_value = 1 and
        (sub.text_value = 'free' or (sub.text_value = 'pro' and public.is_pro(p_user))) and
        u.kyc_level >= case account.text_value when 'NotVerify' then 0 when 'Verify_1' then 1
            when 'Verify_2' then 2 when 'Verify_3' then 3 else 4 end, false)), false)
    from unnest(case p_feature when 'ChatSend' then array['ChatGame','ChatSend']
        when 'Game' then array['ChatGame','GamesView','Game'] when 'WalletPay' then array['Wallet','WalletPay']
        else array[p_feature] end) f(key)
    join public.app_user u on u.user_id = p_user
    left join public.base_setting active on active.name = 'IsActive_' || f.key
    left join public.base_setting sub on sub.name = 'Subscription_' || f.key
    left join public.base_setting account on account.name = 'Account_' || f.key $function$

