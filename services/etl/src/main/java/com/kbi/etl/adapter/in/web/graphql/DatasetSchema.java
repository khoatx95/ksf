package com.kbi.etl.adapter.in.web.graphql;

import static graphql.Scalars.GraphQLBoolean;
import static graphql.Scalars.GraphQLFloat;
import static graphql.Scalars.GraphQLInt;
import static graphql.Scalars.GraphQLString;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLNonNull.nonNull;

import com.kbi.etl.adapter.in.web.mapping.CursorCodec;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.application.model.identity.DataClient;
import com.kbi.etl.application.model.query.DatasetQuery;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.DatasetPage;
import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.in.ReadDatasetsUseCase;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.model.ColumnType;
import graphql.schema.DataFetcher;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.GraphQLArgument;
import graphql.schema.GraphQLCodeRegistry;
import graphql.schema.GraphQLFieldDefinition;
import graphql.schema.GraphQLInputObjectType;
import graphql.schema.GraphQLInputType;
import graphql.schema.GraphQLList;
import graphql.schema.GraphQLObjectType;
import graphql.schema.GraphQLOutputType;
import graphql.schema.GraphQLScalarType;
import graphql.schema.GraphQLSchema;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Makes the graph of datasets: a field, a type and a filter for each. The graph of all datasets is
 * the contract in {@code api/schema.graphqls}.
 */
public final class DatasetSchema {

  static final String LIMIT = "limit";
  private static final String CURSOR = "cursor";
  private static final String FILTER = "filter";
  private static final String ITEMS = "items";
  private static final String REFRESHED = "refreshedAt";
  private static final String NEXT = "nextCursor";

  private final ReadDatasetsUseCase readDatasets;

  /** Reads with the use case. */
  public DatasetSchema(ReadDatasetsUseCase readDatasets) {
    this.readDatasets = readDatasets;
  }

  /** The graph of the datasets. */
  public GraphQLSchema of(List<PublishedDataset> datasets) {
    GraphQLObjectType.Builder query =
        GraphQLObjectType.newObject()
            .name("Query")
            .field(
                field("datasets", "The datasets that the client may read.", listOf(about()))
                    .build());
    GraphQLCodeRegistry.Builder code =
        GraphQLCodeRegistry.newCodeRegistry()
            .dataFetcher(
                coordinates("Query", "datasets"),
                (DataFetcher<?>) environment -> describe(datasets));
    for (PublishedDataset dataset : datasets) {
      query.field(page(dataset));
      code.dataFetcher(
          coordinates("Query", dataset.field()),
          (DataFetcher<?>) environment -> read(dataset, environment));
    }
    return GraphQLSchema.newSchema().query(query.build()).codeRegistry(code.build()).build();
  }

  private static GraphQLObjectType about() {
    return GraphQLObjectType.newObject()
        .name("Dataset")
        .description("A published dataset.")
        .field(field("name", "Its name.", nonNull(GraphQLString)))
        .field(field("description", "What it holds.", nonNull(GraphQLString)))
        .field(field(REFRESHED, "When its data was last refreshed.", DatasetScalars.DATE_TIME))
        .build();
  }

  private List<Map<String, @Nullable Object>> describe(List<PublishedDataset> datasets) {
    return datasets.stream()
        .map(dataset -> {
          Map<String, @Nullable Object> values = new HashMap<>();
          values.put("name", dataset.name().value());
          values.put("description", dataset.description());
          values.put(REFRESHED, readDatasets.refreshedAt(dataset).orElse(null));
          return values;
        })
        .toList();
  }

  private static GraphQLFieldDefinition page(PublishedDataset dataset) {
    String name = dataset.field();
    String type = name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    GraphQLObjectType.Builder item =
        GraphQLObjectType.newObject().name(type).description(dataset.description());
    GraphQLInputObjectType.Builder filter =
        GraphQLInputObjectType.newInputObject()
            .name(type + "Filter")
            .description("The records that have all of these values.");
    for (PublishedColumn column : dataset.columns()) {
      GraphQLScalarType scalar = scalar(column.type());
      item.field(
          field(
              column.field(),
              column.description(),
              dataset.key().contains(column) ? nonNull(scalar) : scalar));
      if (column.isFilter()) {
        filter.field(
            field -> field.name(column.field()).description(column.description()).type(scalar));
      }
    }
    GraphQLObjectType page =
        GraphQLObjectType.newObject()
            .name(type + "Page")
            .description("Some of the records.")
            .field(field(ITEMS, "The records.", listOf(item.build())))
            .field(
                field(
                    REFRESHED,
                    "When the data was last refreshed.",
                    nonNull(DatasetScalars.DATE_TIME)))
            .field(field(NEXT, "The cursor of the next page; none on the last.", GraphQLString))
            .build();
    return field(name, dataset.description(), page)
        .argument(argument(FILTER, "Which records.", filter.build()))
        .argument(
            argument(LIMIT, "How many records at most, up to 100.", GraphQLInt)
                .transform(limit -> limit.defaultValueProgrammatic(PageQuery.DEFAULT_LIMIT)))
        .argument(argument(CURSOR, "The nextCursor of the page before.", GraphQLString))
        .build();
  }

  private static GraphQLFieldDefinition.Builder field(
      String name, String description, GraphQLOutputType type) {
    return GraphQLFieldDefinition.newFieldDefinition()
        .name(name)
        .description(description)
        .type(type);
  }

  private static GraphQLArgument argument(String name, String description, GraphQLInputType type) {
    return GraphQLArgument.newArgument().name(name).description(description).type(type).build();
  }

  private static GraphQLOutputType listOf(GraphQLObjectType type) {
    return nonNull(GraphQLList.list(nonNull(type)));
  }

  private static GraphQLScalarType scalar(ColumnType type) {
    return switch (type.name()) {
      case "STRING" -> GraphQLString;
      case "BOOLEAN" -> GraphQLBoolean;
      case "DOUBLE" -> GraphQLFloat;
      case "BIGINT" -> DatasetScalars.LONG;
      case "DATE" -> DatasetScalars.DATE;
      case "TIMESTAMP" -> DatasetScalars.DATE_TIME;
      default -> throw new IllegalArgumentException("GraphQL shows no " + type.name());
    };
  }

  private Map<String, @Nullable Object> read(
      PublishedDataset dataset, DataFetchingEnvironment environment) {
    int limit = environment.<Integer>getArgumentOrDefault(LIMIT, PageQuery.DEFAULT_LIMIT);
    if (limit < 1 || limit > PageQuery.MAX_LIMIT) {
      throw new InvalidRequestException("INVALID_LIMIT", "A page has 1 to 100 records");
    }
    Map<String, String> filters = new HashMap<>();
    environment
        .<Map<String, @Nullable Object>>getArgumentOrDefault(FILTER, Map.of())
        .forEach((field, value) -> {
          if (value != null) {
            filters.put(field, value.toString());
          }
        });
    DatasetPage page =
        readDatasets.read(
            Objects.requireNonNull(environment.getGraphQlContext().get(DataClient.class)),
            new DatasetQuery(
                dataset.name().value(),
                filters,
                PageWebMapper.query(limit, environment.getArgument(CURSOR))));
    Map<String, @Nullable Object> values = new HashMap<>();
    values.put(ITEMS, page.items());
    values.put(REFRESHED, page.refreshedAt());
    String next = page.next();
    values.put(NEXT, next == null ? null : CursorCodec.encode(next));
    return values;
  }
}
