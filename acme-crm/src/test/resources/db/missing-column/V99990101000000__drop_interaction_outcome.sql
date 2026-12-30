-- Test only: the entity InteractionEntity has a column that no migration creates.
alter table interaction drop column outcome;
