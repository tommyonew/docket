# Joins the records of one answer of the UK Trade Tariff API and keeps the import measures.
# It does not decide what a measure means. That is the work of TariffReader.
# Whatever is missing or unexpected stops the recording, because a gap would look like "no condition" or "no unit".

(.included | map({key: "\(.type)/\(.id)", value: .}) | from_entries) as $records
| def record($type; $id): $records["\($type)/\($id)"] // error("\($type) \($id) is missing in the answer");
  def field($name): if type == "object" and has($name) then .[$name] else error("\($name) is missing in the answer") end;
  def related($name): field("relationships") | field($name) | field("data");
  def country: test("^[A-Z]{2}$");
  def day:
    if . == null then null
    elif test("T(00:00:00|23:59:59)\\.000Z$") then .[0:10]
    else error("unexpected time in \(.)") end;
  def text: if . == null then null else tostring end;
  def component:
    {
      expression: field("duty_expression_id"),
      amount: (field("duty_amount") | text),
      money: field("monetary_unit_code"),
      unit: field("measurement_unit_code"),
      qualifier: field("measurement_unit_qualifier_code")
    };
  def condition:
    {
      code: field("condition_code"),
      action: field("action_code"),
      document: (field("document_code") | if . == "" then null else . end),
      amount: (field("condition_duty_amount") | text)
    };
  def additional: # Most measures do not have this relationship at all.
    .relationships.additional_code.data
    | if . == null then null
      else record("additional_code"; .id).attributes | {code: field("code"), description: field("description")} end;
  def measure:
    related("measure_type").id as $typeId
    | record("measure_type"; $typeId).attributes as $type
    | {
        id: (.attributes | field("id")),
        typeId: $typeId,
        series: ($type | field("measure_type_series_id")),
        description: ($type | field("description")),
        area: related("geographical_area").id,
        excluded: [related("excluded_countries")[].id],
        from: (.attributes | field("effective_start_date") | day),
        until: (.attributes | field("effective_end_date") | day),
        additionalCode: additional,
        duty: (record("duty_expression"; related("duty_expression").id).attributes | field("base")),
        components: [related("measure_components")[] | record("measure_component"; .id).attributes | component],
        conditions: [related("measure_conditions")[] | record("measure_condition"; .id).attributes | condition]
      };
  def countries($area):
    [record("geographical_area"; $area) | related("children_geographical_areas")[].id]
    | if length == 0 then error("the area \($area) has no countries") else sort end;
  def lines: map("    " + .) | join(",\n");

  .data
| if .attributes.goods_nomenclature_item_id != $code then error("the answer is about another code") end
| (
    if .type == "commodity" then [related("import_measures")[] | record("measure"; .id) | measure]
    elif .type == "heading" and .attributes.declarable == false then []
    else error("unexpected: type \(.type), declarable \(.attributes.declarable)") end
  ) as $measures
| (
    [$measures[] | .area, .excluded[]] | unique | map(select(country | not))
    | map({area: ., members: countries(.)})
  ) as $areas
| "{",
  "  \"source\": \({url: $url, fetchedOn: $day, sha256: $hash} | tojson),",
  "  \"code\": \($code | tojson),",
  "  \"type\": \(.type | tojson),",
  "  \"declarable\": \(.attributes | field("declarable") | tojson),",
  "  \"description\": \(.attributes | field("description_plain") | tojson),",
  "  \"areas\": {",
  ($areas | map("\(.area | tojson): \(.members | tojson)") | lines),
  "  },",
  "  \"measures\": [",
  ($measures | map(tojson) | lines),
  "  ]",
  "}"
