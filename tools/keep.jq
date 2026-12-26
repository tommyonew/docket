# Joins the records of one answer of the UK Trade Tariff API and keeps the import measures.
# It decides nothing, because the tests of TariffReader cannot see this file.
# A record that is missing, or a date with an unexpected time, stops the recording.

(.included | map({key: "\(.type)/\(.id)", value: .}) | from_entries) as $records
| def record($type; $id): $records["\($type)/\($id)"] // error("\($type) \($id) is missing in the answer");
  def related($name): .relationships[$name].data;
  def country: test("^[A-Z]{2}$");
  def day:
    if . == null then null
    elif test("T(00:00:00|23:59:59)\\.000Z$") then .[0:10]
    else error("unexpected time in \(.)") end;
  def component:
    {
      expression: .duty_expression_id,
      amount: (.duty_amount | if . == null then null else tostring end),
      money: .monetary_unit_code,
      unit: .measurement_unit_code,
      qualifier: .measurement_unit_qualifier_code
    };
  def condition:
    {
      code: .condition_code,
      action: .action_code,
      document: (.document_code | if . == "" then null else . end),
      amount: (.condition_duty_amount | if . == null then null else tostring end)
    };
  def measure:
    related("measure_type").id as $typeId
    | record("measure_type"; $typeId).attributes as $type
    | {
        id: .attributes.id,
        typeId: $typeId,
        series: $type.measure_type_series_id,
        description: $type.description,
        area: related("geographical_area").id,
        excluded: [related("excluded_countries")[].id],
        from: (.attributes.effective_start_date | day),
        until: (.attributes.effective_end_date | day),
        additionalCode: (
          related("additional_code")
          | if . == null then null else record("additional_code"; .id).attributes | {code, description} end
        ),
        duty: record("duty_expression"; related("duty_expression").id).attributes.base,
        components: [related("measure_components")[] | record("measure_component"; .id).attributes | component],
        conditions: [related("measure_conditions")[] | record("measure_condition"; .id).attributes | condition]
      };
  def lines: map("    " + .) | join(",\n");

  .data
| if .attributes.goods_nomenclature_item_id != $code then error("the answer is about another code") end
| (
    if .type == "commodity" then [related("import_measures")[] | record("measure"; .id) | measure]
    elif .type == "heading" then []
    else error("unexpected type \(.type)") end
  ) as $measures
| (
    [$measures[] | .area, .excluded[]] | unique | map(select(country | not))
    | map({area: ., members: ([record("geographical_area"; .) | related("children_geographical_areas")[].id] | sort)})
  ) as $areas
| "{",
  "  \"source\": \({url: $url, fetchedOn: $day, sha256: $hash} | tojson),",
  "  \"code\": \($code | tojson),",
  "  \"type\": \(.type | tojson),",
  "  \"declarable\": \(.attributes.declarable | tojson),",
  "  \"description\": \(.attributes.description_plain | tojson),",
  "  \"areas\": {",
  ($areas | map("\(.area | tojson): \(.members | tojson)") | lines),
  "  },",
  "  \"measures\": [",
  ($measures | map(tojson) | lines),
  "  ]",
  "}"
