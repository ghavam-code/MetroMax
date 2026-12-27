"""Build the same validated network projection as production, without keys or network."""

from publish.reference_catalog import mobile, network, sha


def main():
    version, tables = network()
    payload = mobile(version, tables)
    print("data_version", version, "stations", len(tables["station"]["rows"]))
    print("gzip_bytes", len(payload), "sha256", sha(payload))
    print("local dry-run ok; nothing was published")


if __name__ == "__main__":
    main()
