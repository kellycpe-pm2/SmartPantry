BEGIN;

-- Uses the existing transfer transaction and its unique source-item link.
CREATE OR REPLACE FUNCTION public.shopping_add_batch_v1(p_payload jsonb)
RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp AS $$
DECLARE
  owner_id uuid := auth.uid();
  source_id bigint := (p_payload->>'id')::bigint;
  item public.shopping_list_item%ROWTYPE;
  ingredient_name text;
  batch_id bigint;
  result jsonb;
  amount numeric := (p_payload->>'quantity')::numeric;
  total_cost numeric := (p_payload->>'total_cost')::numeric;
BEGIN
  IF owner_id IS NULL THEN
    RAISE EXCEPTION 'Please sign in again.';
  END IF;

  SELECT * INTO item FROM public.shopping_list_item s
  WHERE s.shopping_list_item_id = source_id AND s.user_id = owner_id
  FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Shopping item no longer exists.'; END IF;

  SELECT b."IngredientUser_Id" INTO batch_id FROM public."Ingredient_User" b
  WHERE b.user_id = owner_id AND b.source_shopping_item_id = source_id;
  IF FOUND THEN RETURN jsonb_build_object('batchId', batch_id, 'stored', true); END IF;

  IF NOT item.shopping_list_item_is_purchased THEN
    RAISE EXCEPTION 'Mark this item Purchased before adding it to the pantry.';
  END IF;
  SELECT i."ingredientName" INTO ingredient_name FROM public.ingredient i
  WHERE i."ingredientId" = item.ingredient_id
    AND (i."userId" = owner_id OR i."userId" IS NULL OR i.is_publish);
  IF NOT FOUND THEN RAISE EXCEPTION 'Ingredient is unavailable.'; END IF;
  IF amount IS NULL OR amount <= 0 OR amount::text IN ('NaN','Infinity','-Infinity')
     OR (total_cost IS NOT NULL AND (total_cost < 0 OR total_cost::text IN ('NaN','Infinity','-Infinity'))) THEN
    RAISE EXCEPTION 'Enter a valid quantity and purchase cost.';
  END IF;

  result := public.shopping_v5('transfer', jsonb_build_object(
    'id', source_id,
    'owner_id', owner_id,
    'name', ingredient_name,
    'quantity', amount,
    'unit', p_payload->>'unit',
    'location', p_payload->>'location',
    'purchase_date', (now() AT TIME ZONE 'Asia/Kuala_Lumpur')::date,
    'expiry_date', p_payload->>'expiry_date'
  ));
  UPDATE public."Ingredient_User" b
  SET ingredient_user_unit_price = total_cost / amount,
      ingredient_user_price_unit = CASE WHEN total_cost IS NOT NULL THEN b.quantity_unit END
  WHERE b."IngredientUser_Id" = (result->>'batchId')::bigint
    AND b.user_id = owner_id AND b.source_shopping_item_id = source_id
    AND b."ingredientId" = item.ingredient_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Could not confirm the pantry batch.'; END IF;
  RETURN result;
END;
$$;

REVOKE ALL ON FUNCTION public.shopping_add_batch_v1(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.shopping_add_batch_v1(jsonb) TO authenticated;
NOTIFY pgrst, 'reload schema';
COMMIT;
